package dev.genesshoan.fitnesstrackerapi.security;

import org.springframework.aot.hint.annotation.RegisterReflectionForBinding;
import org.springframework.context.annotation.Configuration;

/**
 * Registers the JWT principal for reflection.
 *
 * <p>The principal is written to the response body of the endpoints that expose the current
 * user, so it has to be registered for reflection. In a GraalVM native image a missing
 * registration fails the request with a missing reflection registration error.
 */
@Configuration
@RegisterReflectionForBinding(JwtPrincipal.class)
public class JwtBindingConfig {}
