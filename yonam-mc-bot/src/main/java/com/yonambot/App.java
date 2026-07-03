package com.yonambot;

import lombok.extern.slf4j.Slf4j;
import picocli.CommandLine;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;

import java.util.concurrent.CountDownLatch;

@Slf4j
@Command(name = "yonambot", mixinStandardHelpOptions = true, version = "1.0",
         description = "Starts the Minecraft bot and connects to a server.")
public class App implements Runnable {

    private static final CountDownLatch keepAliveLatch = new CountDownLatch(1);

    // Define named options with explicit defaults
    @Option(names = {"-h", "--host"}, description = "Server host address", defaultValue = "localhost")
    private String host;

    @Option(names = {"-p", "--port"}, description = "Server port", defaultValue = "25565")
    private int port;

    @Option(names = {"-j", "--jump-interval"}, description = "Interval in milliseconds between periodic jumps", defaultValue = "2500")
    private int jumpInterval;

    public static void main(String[] args) {
        // Picocli parses arguments and injects them right into an instance of App, then runs it
        int exitCode = new CommandLine(new App()).execute(args);
        if (exitCode != 0) {
            System.exit(exitCode);
        }
    }

    @Override
    public void run() {
        log.info("Starting bot target configuration -> Host: {}, Port: {}.", host, port);

        // 1. Initialize Bot Singleton
        Bot bot = Bot.start(); 

        // 2. Initialize and Register the split Physics pipeline modules
        log.info("Spawning decoupled physics pipeline and movement controllers...");
        new PhysicsCore(); // Registers itself as an active effector via super()
        new ImpactEffector();

        // 3. Spawns the out-of-band jumping clock loop targeting the controller
        log.info("Activating periodic JumpTask clock tracking every {}ms.", jumpInterval);
        JumpTask jumpTask = new JumpTask(jumpInterval);

        // Add a clean hooks link to shut down the extra task thread gracefully alongside the bot singleton
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            log.info("[Shutdown Hook] Stopping JumpTask worker thread pools...");
            jumpTask.stop();
        }, "JumpTask-Shutdown-Hook"));

        // 4. Fire network connection
        bot.connect(host, port);

        // 5. Block main thread
        try {
            keepAliveLatch.await();
        } catch (InterruptedException e) {
            log.error("Main execution thread interrupted: {}", e.getMessage());
            Thread.currentThread().interrupt();
        }
    }
}