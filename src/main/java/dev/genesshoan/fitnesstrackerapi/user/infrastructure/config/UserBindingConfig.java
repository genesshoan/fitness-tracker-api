package dev.genesshoan.fitnesstrackerapi.user.infrastructure.config;

import org.springframework.aot.hint.annotation.RegisterReflectionForBinding;
import org.springframework.context.annotation.Configuration;

import dev.genesshoan.fitnesstrackerapi.user.application.port.in.result.PendingVerificationUser;
import dev.genesshoan.fitnesstrackerapi.user.application.port.in.result.RefreshUserData;
import dev.genesshoan.fitnesstrackerapi.user.application.port.in.result.UserCredentials;

/**
 * Registers the user payloads that Jackson binds for reflection.
 *
 * <p>The payloads are read from the request body and written to the response body, so they have
 * to be registered for reflection. In a GraalVM native image a missing registration fails the
 * request with a missing reflection registration error.
 */
@Configuration
@RegisterReflectionForBinding({UserCredentials.class, RefreshUserData.class, PendingVerificationUser.class})
public class UserBindingConfig {}
