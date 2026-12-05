package com.garbigo.collection;

import com.garbigo.collection.settings.RuntimeSettingsBootListener;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.openfeign.EnableFeignClients;
import org.springframework.data.mongodb.config.EnableMongoAuditing;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableFeignClients
@EnableMongoAuditing
@EnableScheduling
public class GarbigoCollectionServiceApplication {

    public static void main(String[] args) {
        SpringApplication application = new SpringApplication(GarbigoCollectionServiceApplication.class);
        // Puts the settings saved from the admin dashboard in front of .env before any bean is built.
        application.addListeners(new RuntimeSettingsBootListener());
        application.run(args);
    }
}