package br.ufsm.codeanalyzer.config;

import br.ufsm.codeanalyzer.execucao.ExecutorTestes;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Ao iniciar, detecta em segundo plano quais ferramentas de teste estão instaladas e registra no
 * log. Também aquece o cache da detecção para que a primeira requisição não espere por isso.
 */
@Component
public class InicializacaoLog {

    private static final Logger log = LoggerFactory.getLogger(InicializacaoLog.class);

    private final List<ExecutorTestes> executores;

    public InicializacaoLog(List<ExecutorTestes> executores) {
        this.executores = executores;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void detectarFerramentas() {
        Thread.ofVirtual().name("deteccao-ferramentas").start(() -> {
            for (ExecutorTestes e : executores) {
                log.info("Execução de testes {}: {} ({})", e.linguagem().nome(),
                        e.disponivel() ? "disponível" : "INDISPONÍVEL", e.ferramenta());
            }
        });
    }
}
