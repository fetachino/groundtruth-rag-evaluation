package io.groundtruth;

import java.nio.file.Path;

import io.groundtruth.cli.CliContext;
import io.groundtruth.cli.GroundtruthCli;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;

/**
 * Entry point. Dispatches to the CLI for command-line subcommands, or boots the
 * Spring Boot server (REST API + inspection UI) when no CLI subcommand is given.
 *
 * The workspace root can be set with the {@code groundtruth.root} system property;
 * it defaults to the working directory.
 */
@SpringBootApplication
public class GroundtruthApplication {

    public static void main(String[] args) {
        if (args.length > 0 && GroundtruthCli.isCliCommand(args[0])) {
            System.exit(GroundtruthCli.execute(args));
        }
        SpringApplication.run(GroundtruthApplication.class, args);
    }

    @Bean
    public CliContext cliContext(org.springframework.core.env.Environment env) {
        String root = env.getProperty("groundtruth.root", ".");
        return CliContext.atRoot(Path.of(root));
    }
}
