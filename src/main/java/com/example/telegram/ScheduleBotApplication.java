package com.example.telegram;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.ApplicationContext;

@SpringBootApplication
public class ScheduleBotApplication {

    private static final Logger logger = LoggerFactory.getLogger(ScheduleBotApplication.class);

    public static void main(String[] args) {
        ApplicationContext context = SpringApplication.run(ScheduleBotApplication.class, args);

        // Проверяем, что бот зарегистрирован
        try {
            ScheduleBot bot = context.getBean(ScheduleBot.class);
            logger.info("✅ ScheduleBot bean found! Username: {}", bot.getBotUsername());
        } catch (Exception e) {
            logger.error("❌ ScheduleBot bean NOT FOUND! Error: {}", e.getMessage());
        }
    }
}