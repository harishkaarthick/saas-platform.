package com.saas.platform.integration;

import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.containers.RabbitMQContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.utility.DockerImageName;

public final class TestContainerConfiguration {
    private static boolean started;

    public static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>(
            DockerImageName.parse("postgres:16-alpine"))
            .withDatabaseName("saas_test")
            .withUsername("test")
            .withPassword("test");

    public static final GenericContainer<?> REDIS = new GenericContainer<>(
            DockerImageName.parse("redis:7-alpine"))
            .withExposedPorts(6379)
            .waitingFor(Wait.forListeningPort());

    public static final RabbitMQContainer RABBITMQ = new RabbitMQContainer(
            DockerImageName.parse("rabbitmq:4.2.9-management-alpine"))
            .withExposedPorts(5672, 15672);

    public static synchronized void start() {
        if (started) {
            return;
        }
        try {
            POSTGRES.start();
            REDIS.start();
            RABBITMQ.start();
            started = true;
            Runtime.getRuntime().addShutdownHook(new Thread(TestContainerConfiguration::stop,
                    "testcontainers-shutdown"));
        } catch (RuntimeException exception) {
            stopContainer(RABBITMQ);
            stopContainer(REDIS);
            stopContainer(POSTGRES);
            throw exception;
        }
    }

    private static void stop() {
        stopContainer(RABBITMQ);
        stopContainer(REDIS);
        stopContainer(POSTGRES);
    }

    private static void stopContainer(org.testcontainers.lifecycle.Startable container) {
        try {
            container.stop();
        } catch (RuntimeException ignored) {
            // Best-effort shutdown of only this test JVM's disposable containers.
        }
    }

    private TestContainerConfiguration() {
    }
}
