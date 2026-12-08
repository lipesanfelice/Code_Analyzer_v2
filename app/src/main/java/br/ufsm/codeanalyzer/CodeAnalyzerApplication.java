package br.ufsm.codeanalyzer;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Ferramenta web para análise de código e geração automática de testes unitários com IA.
 */
@SpringBootApplication
@ConfigurationPropertiesScan
@EnableScheduling
public class CodeAnalyzerApplication {

    public static void main(String[] args) {
        SpringApplication.run(CodeAnalyzerApplication.class, args);
    }
}
