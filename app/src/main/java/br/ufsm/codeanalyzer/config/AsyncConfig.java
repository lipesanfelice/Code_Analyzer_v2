package br.ufsm.codeanalyzer.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

/**
 * Pool de threads limitado para as análises: evita que muitos envios simultâneos
 * esgotem a cota da IA ou os recursos da máquina.
 */
@Configuration
public class AsyncConfig {

    public static final String EXECUTOR_ANALISES = "executorAnalises";

    @Bean(name = EXECUTOR_ANALISES)
    public ThreadPoolTaskExecutor executorAnalises(AppProperties props) {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(props.jobs().maxConcorrentes());
        executor.setMaxPoolSize(props.jobs().maxConcorrentes());
        executor.setQueueCapacity(props.jobs().maxNaFila());
        executor.setThreadNamePrefix("analise-");
        executor.setWaitForTasksToCompleteOnShutdown(false);
        executor.initialize();
        return executor;
    }
}
