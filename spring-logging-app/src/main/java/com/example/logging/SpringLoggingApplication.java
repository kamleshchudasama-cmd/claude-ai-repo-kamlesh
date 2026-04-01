package com.example.logging;

import com.example.logging.entity.LogEntry;
import com.example.logging.repository.LogEntryRepository;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;

@SpringBootApplication
public class SpringLoggingApplication {

    public static void main(String[] args) {
        SpringApplication.run(SpringLoggingApplication.class, args);
    }

    // Seed some sample log entries on startup
    @Bean
    CommandLineRunner initData(LogEntryRepository repository) {
        return args -> {
            repository.save(new LogEntry("INFO",  "Application started successfully", "SpringLoggingApplication"));
            repository.save(new LogEntry("DEBUG", "Loading configuration from application.properties", "ConfigLoader"));
            repository.save(new LogEntry("INFO",  "Database connection established", "DataSourceConfig"));
            repository.save(new LogEntry("WARN",  "Memory usage above 70%", "HealthMonitor"));
            repository.save(new LogEntry("ERROR", "Failed to connect to external payment service", "PaymentService"));
            repository.save(new LogEntry("INFO",  "User 'admin' logged in", "AuthService"));
            repository.save(new LogEntry("WARN",  "Deprecated API endpoint called: /api/v1/users", "UserController"));
            repository.save(new LogEntry("ERROR", "NullPointerException in OrderService.processOrder()", "OrderService"));
            repository.save(new LogEntry("INFO",  "Scheduled job 'DailyReport' completed", "SchedulerService"));
            repository.save(new LogEntry("DEBUG", "Cache miss for key: user:42", "CacheService"));
            System.out.println("\n========================================");
            System.out.println("  Spring Logging App is running!");
            System.out.println("  API  : http://localhost:8080/api/logs");
            System.out.println("  H2   : http://localhost:8080/h2-console");
            System.out.println("  JDBC : jdbc:h2:mem:logsdb");
            System.out.println("========================================\n");
        };
    }
}
