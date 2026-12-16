package com.zeno;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

/**
 * Entry point for the Project Zeno backend.
 */
@SpringBootApplication
@ConfigurationPropertiesScan
public class ZenoApplication {

    public static void main(String[] args) {
        SpringApplication.run(ZenoApplication.class, args);
    }
}
