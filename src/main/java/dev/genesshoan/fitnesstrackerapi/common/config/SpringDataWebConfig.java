package dev.genesshoan.fitnesstrackerapi.common.config;

import java.util.List;

import org.springframework.aot.hint.MemberCategory;
import org.springframework.aot.hint.RuntimeHints;
import org.springframework.aot.hint.RuntimeHintsRegistrar;
import org.springframework.aot.hint.TypeReference;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.ImportRuntimeHints;
import org.springframework.data.domain.AbstractPageRequest;
import org.springframework.data.domain.Limit;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;

/**
 * Registers the Spring Data types that the API serializes.
 *
 * <p>Paginated endpoints return a {@code Page}, which Jackson serializes by reading the
 * getters of the concrete implementation. In a GraalVM native image those getters have to be
 * registered for reflection, otherwise serializing a page fails with a missing reflection
 * registration error.
 */
@Configuration
@ImportRuntimeHints(SpringDataWebConfig.SpringDataHints.class)
public class SpringDataWebConfig {

    static class SpringDataHints implements RuntimeHintsRegistrar {

        @Override
        public void registerHints(RuntimeHints hints, ClassLoader classLoader) {
            hints.reflection()
                    .registerTypes(
                            List.of(
                                    TypeReference.of(AbstractPageRequest.class),
                                    TypeReference.of(PageRequest.class),
                                    TypeReference.of(PageImpl.class),
                                    TypeReference.of("org.springframework.data.domain.Chunk"),
                                    TypeReference.of(Sort.class),
                                    TypeReference.of(Sort.Order.class),
                                    TypeReference.of(Limit.class)),
                            hint -> hint.withMembers(
                                    MemberCategory.INVOKE_PUBLIC_METHODS, MemberCategory.DECLARED_FIELDS));
        }
    }
}
