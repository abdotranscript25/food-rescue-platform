package com.foodrescue.offerservice.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

// Active les tâches planifiées (@Scheduled) du service d'offres
@Configuration
@EnableScheduling
public class SchedulingConfig {
}
