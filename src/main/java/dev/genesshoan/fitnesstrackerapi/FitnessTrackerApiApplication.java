package dev.genesshoan.fitnesstrackerapi;

import org.springframework.aot.hint.annotation.RegisterReflectionForBinding;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;

import dev.genesshoan.fitnesstrackerapi.security.JwtPrincipal;
import dev.genesshoan.fitnesstrackerapi.user.application.port.in.result.PendingVerificationUser;
import dev.genesshoan.fitnesstrackerapi.user.application.port.in.result.RefreshUserData;
import dev.genesshoan.fitnesstrackerapi.user.application.port.in.result.UserCredentials;

@EnableAsync
@EnableScheduling
@SpringBootApplication
@ConfigurationPropertiesScan
@RegisterReflectionForBinding({
    UserCredentials.class,
    RefreshUserData.class,
    PendingVerificationUser.class,
    JwtPrincipal.class
})
public class FitnessTrackerApiApplication {

    public static void main(String[] args) {
        SpringApplication.run(FitnessTrackerApiApplication.class, args);
    }
}
