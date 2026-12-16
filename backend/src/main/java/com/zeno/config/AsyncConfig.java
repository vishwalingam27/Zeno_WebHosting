package com.zeno.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

/**
 * Bounded executor for the asynchronous deployment pipeline. A fixed-size pool
 * with a bounded queue prevents uploads from exhausting server resources.
 */
@Configuration
@EnableAsync
public class AsyncConfig {

    public static final String DEPLOYMENT_EXECUTOR = "deploymentExecutor";

    @Bean(name = DEPLOYMENT_EXECUTOR)
    public ThreadPoolTaskExecutor deploymentExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(2);
        executor.setMaxPoolSize(4);
        executor.setQueueCapacity(50);
        executor.setThreadNamePrefix("zeno-deploy-");
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(15);
        executor.initialize();
        return executor;
    }
}
