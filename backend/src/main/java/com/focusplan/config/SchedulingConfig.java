package com.focusplan.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/** Enables @Scheduled jobs. Each job's cron is a property; set it to "-" to switch that job off. */
@Configuration
@EnableScheduling
public class SchedulingConfig {}
