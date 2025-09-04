package com.example.imservice.config;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import redis.embedded.RedisServer;

import javax.annotation.PostConstruct;
import javax.annotation.PreDestroy;
import java.io.IOException;
import java.net.ServerSocket;

@Configuration
@Slf4j
@ConditionalOnProperty(name = "app.redis.embedded.enabled", havingValue = "true", matchIfMissing = true)
public class EmbeddedRedisConfig {

    @Value("${spring.redis.port:6380}")
    private int redisPort;

    private RedisServer redisServer;
    private boolean redisStarted = false;

    @PostConstruct
    public void startRedis() {
        try {
            log.info("Attempting to start embedded Redis server...");
            
            // Try to find an available port starting from the configured port
            int port = findAvailablePort(redisPort);
            log.info("Found available port: {}", port);
            
            // Create the simplest possible Redis server
            redisServer = new RedisServer(port);
            redisServer.start();
            redisStarted = true;
            
            log.info("✅ Embedded Redis server started successfully on port {}", port);
            
            // Update the application properties
            System.setProperty("spring.redis.port", String.valueOf(port));
            System.setProperty("redis.available", "true");
            
        } catch (Exception e) {
            log.warn("❌ Failed to start embedded Redis: {}", e.getMessage());
            log.warn("This might be due to missing Redis binaries or OS compatibility issues");
            log.info("Application will continue without Redis functionality");
            System.setProperty("redis.available", "false");
            redisStarted = false;
        }
    }

    private int findAvailablePort(int startPort) {
        for (int port = startPort; port < startPort + 100; port++) {
            if (isPortAvailable(port)) {
                log.debug("Port {} is available", port);
                return port;
            }
            log.debug("Port {} is in use", port);
        }
        log.warn("No available port found in range {}-{}, using default {}", 
                startPort, startPort + 99, startPort);
        return startPort; // Fallback to original port
    }
    
    private boolean isPortAvailable(int port) {
        try (ServerSocket socket = new ServerSocket(port)) {
            socket.setReuseAddress(true);
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    @PreDestroy
    public void stopRedis() {
        if (redisServer != null && redisStarted) {
            try {
                redisServer.stop();
                log.info("✅ Embedded Redis server stopped successfully");
            } catch (Exception e) {
                log.warn("Error stopping embedded Redis: {}", e.getMessage());
            }
        }
    }
    
    public boolean isRedisStarted() {
        return redisStarted;
    }
}