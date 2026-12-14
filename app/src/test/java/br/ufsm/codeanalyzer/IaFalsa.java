package br.ufsm.codeanalyzer;

import br.ufsm.codeanalyzer.ia.ClienteIa;
import br.ufsm.codeanalyzer.ia.IaException;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/**
 * IA de mentira para os testes: responde conforme a etapa (identificada pelo prompt de sistema)
 * e registra as chamadas recebidas.
 */
public class IaFalsa implements ClienteIa {

    public final Deque<String> codigos = new ArrayDeque<>();
    public final List<String> etapasChamadas = new ArrayList<>();
    public final List<String> promptsUsuario = new ArrayList<>();
    public volatile RuntimeException erro;
    public volatile boolean configurada = true;
    public volatile long atrasoMs;
    public volatile String problema;

    @Override
    public synchronized String completar(String sistema, String usuario) {
        String etapa = sistema.contains("revisão de código") ? "analise"
                : sistema.contains("corrigir testes") ? "correcao"
                : sistema.contains("explica testes") ? "explicacao"
                : "geracao";
        etapasChamadas.add(etapa);
        promptsUsuario.add(usuario);
        if (atrasoMs > 0) {
            try {
                wait(atrasoMs);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IaException("Chamada à IA interrompida.", e);
            }
        }
        if (erro != null) {
            throw erro;
        }
        return switch (etapa) {
            case "analise" -> "## Resumo\nCalcula coisas.\n## Prioridades de teste\n1. divisão por zero";
            case "explicacao" -> "- **divide**: verifica a divisão.\n\n## Lacunas\nNenhuma.";
            default -> {
                String c = codigos.isEmpty() ? "// sem código" : codigos.poll();
                yield "Aqui está o teste:\n\n```java\n" + c + "\n```\nEspero que ajude!";
            }
        };
    }

    @Override
    public boolean configurado() {
        return configurada;
    }

    @Override
    public java.util.Optional<String> problema() {
        return java.util.Optional.ofNullable(problema);
    }

    @Override
    public String descricao() {
        return "falsa / modelo-de-teste";
    }
}
