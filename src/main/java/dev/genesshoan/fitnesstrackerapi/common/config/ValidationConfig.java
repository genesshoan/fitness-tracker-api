package dev.genesshoan.fitnesstrackerapi.common.config;

import org.springframework.aot.hint.MemberCategory;
import org.springframework.aot.hint.RuntimeHints;
import org.springframework.aot.hint.RuntimeHintsRegistrar;
import org.springframework.aot.hint.TypeReference;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.ImportRuntimeHints;

import dev.genesshoan.fitnesstrackerapi.common.annotation.TimezoneValidator;

/**
 * Registers the constraint validators of the application for reflection.
 *
 * <p>Hibernate Validator instantiates the validators of a constraint through reflection. The
 * built-in validators are registered by Spring Boot, but a validator of the application has to be
 * registered explicitly, otherwise it cannot be created inside a GraalVM native image.
 */
@Configuration
@ImportRuntimeHints(ValidationConfig.ConstraintValidatorHints.class)
public class ValidationConfig {

    static class ConstraintValidatorHints implements RuntimeHintsRegistrar {

        @Override
        public void registerHints(RuntimeHints hints, ClassLoader classLoader) {
            hints.reflection()
                    .registerType(
                            TypeReference.of(TimezoneValidator.class), MemberCategory.INVOKE_DECLARED_CONSTRUCTORS);
        }
    }
}
