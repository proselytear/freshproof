package dev.freshproof;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class FreshproofApplication {
    public static void main(String[] args) { SpringApplication.run(FreshproofApplication.class, args); }
}
