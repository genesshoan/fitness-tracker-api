package dev.genesshoan.fitnesstrackerapi.common.image;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.springframework.stereotype.Component;

import dev.genesshoan.fitnesstrackerapi.common.error.exception.ImageProcessingException;
import dev.genesshoan.fitnesstrackerapi.common.error.exception.ImageToolException;
import lombok.RequiredArgsConstructor;

/**
 * Reads and resizes images through the libvips command line tools.
 *
 * <p>Image processing is delegated to {@code vipsheader} and {@code vipsthumbnail} instead of
 * {@code javax.imageio} and {@code thumbnailator}. The JDK imaging stack depends on
 * {@code java.awt}, whose native libraries a GraalVM native image has to ship next to the
 * executable and whose reachability is not part of the native image model. libvips runs as a
 * separate process, so the very same code path behaves identically on the JVM and inside a native
 * image, and it decodes every format the API accepts, including WebP.
 *
 * <p>The tools read and write files, so each invocation works inside its own temporary
 * directory that is removed once the call returns.
 */
@Component
@RequiredArgsConstructor
public class VipsCli {

    private static final Pattern DIMENSIONS = Pattern.compile("(\\d+)x(\\d+)");

    private final VipsProperties properties;

    /**
     * Reads the pixel dimensions of an image.
     *
     * @param content raw image bytes
     * @return the dimensions of the image
     * @throws ImageProcessingException if the image cannot be read
     */
    public ImageDimensions readDimensions(byte[] content) {
        Path workDirectory = createWorkDirectory(content);
        try {
            String output = run(
                    List.of(properties.headerBinary(), inputFile(workDirectory).toString()));
            Matcher matcher = DIMENSIONS.matcher(output);
            if (!matcher.find()) {
                throw new ImageProcessingException("The image dimensions could not be read");
            }
            return new ImageDimensions(Integer.parseInt(matcher.group(1)), Integer.parseInt(matcher.group(2)));
        } finally {
            deleteRecursively(workDirectory);
        }
    }

    /**
     * Generates a square thumbnail of an image.
     *
     * <p>The image is scaled to fill the requested size and cropped from the centre, and the
     * result is re-encoded in the requested format without keeping the metadata of the original.
     *
     * @param content raw image bytes
     * @param size width and height of the thumbnail in pixels
     * @param format output format, such as {@code jpeg}, {@code png} or {@code webp}
     * @param quality output quality between 0 and 1
     * @return the encoded thumbnail
     * @throws ImageProcessingException if the thumbnail cannot be generated
     */
    public byte[] createThumbnail(byte[] content, int size, String format, double quality) {
        Path workDirectory = createWorkDirectory(content);
        try {
            Path output = workDirectory.resolve("output." + extensionFor(format));
            run(List.of(
                    properties.thumbnailBinary(),
                    inputFile(workDirectory).toString(),
                    "--size",
                    size + "x" + size,
                    "--smartcrop",
                    "centre",
                    "-o",
                    output + "[Q=" + Math.round(quality * 100) + ",strip]"));
            return Files.readAllBytes(output);
        } catch (IOException e) {
            throw new ImageProcessingException("The generated thumbnail could not be read", e);
        } finally {
            deleteRecursively(workDirectory);
        }
    }

    private Path createWorkDirectory(byte[] content) {
        Path workDirectory = null;
        try {
            workDirectory = Files.createTempDirectory("image-processing-");
            Files.write(inputFile(workDirectory), content);
            return workDirectory;
        } catch (IOException e) {
            if (workDirectory != null) {
                deleteRecursively(workDirectory);
            }
            throw new ImageToolException("The image could not be written to disk", e);
        }
    }

    private Path inputFile(Path workDirectory) {
        return workDirectory.resolve("input");
    }

    /**
     * Runs a tool and returns everything it wrote, failing when the tool reports an error.
     */
    private String run(List<String> command) {
        Process process = null;
        try {
            process = new ProcessBuilder(command).redirectErrorStream(true).start();
            Process running = process;
            AtomicReference<String> output = new AtomicReference<>("");
            Thread drain = Thread.ofVirtual().start(() -> {
                try (var stream = running.getInputStream()) {
                    output.set(new String(stream.readAllBytes(), StandardCharsets.UTF_8));
                } catch (IOException e) {
                    // the tool output is best effort, the exit code decides the outcome
                }
            });

            long timeoutMillis = properties.timeout().toMillis();
            long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMillis);

            if (!process.waitFor(timeoutMillis, TimeUnit.MILLISECONDS)) {
                process.destroyForcibly();
                throw new ImageToolException("The image tool timed out after " + properties.timeout());
            }

            // The reader has to finish within the same deadline: a process that
            // exits while a child keeps the pipe open would leave the reader
            // waiting for that child instead of for the tool.
            long remainingMillis = TimeUnit.NANOSECONDS.toMillis(deadline - System.nanoTime());
            if (remainingMillis > 0) {
                drain.join(remainingMillis);
            }
            if (drain.isAlive()) {
                process.destroyForcibly();
                throw new ImageToolException("The image tool timed out after " + properties.timeout());
            }

            String text = output.get();
            if (process.exitValue() != 0) {
                throw new ImageProcessingException("The image tool failed: " + text.strip());
            }
            return text;
        } catch (IOException e) {
            throw new ImageToolException("The image tool could not be executed", e);
        } catch (InterruptedException e) {
            if (process != null) {
                process.destroyForcibly();
            }
            Thread.currentThread().interrupt();
            throw new ImageToolException("The image tool was interrupted", e);
        }
    }

    private String extensionFor(String format) {
        return switch (format.toLowerCase(Locale.ROOT)) {
            case "jpeg", "jpg" -> "jpg";
            case "png" -> "png";
            case "webp" -> "webp";
            default -> throw new ImageProcessingException("Unsupported output format: " + format);
        };
    }

    private void deleteRecursively(Path directory) {
        try (Stream<Path> paths = Files.walk(directory)) {
            paths.sorted(Comparator.reverseOrder()).forEach(path -> {
                try {
                    Files.deleteIfExists(path);
                } catch (IOException e) {
                    // the temporary directory is cleaned up by the operating system if needed
                }
            });
        } catch (IOException e) {
            // the temporary directory is cleaned up by the operating system if needed
        }
    }
}
