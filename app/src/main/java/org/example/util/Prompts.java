package org.example.util;

import java.util.HashMap;
import java.util.Map;

public class Prompts {

    // Mapeamento dos frameworks de teste padrões por linguagem
    private static final Map<String, String> FRAMEWORKS_TESTE = new HashMap<>();

    static {
        FRAMEWORKS_TESTE.put("Java", "JUnit 5 e Mockito");
        FRAMEWORKS_TESTE.put("Python", "PyTest");
        FRAMEWORKS_TESTE.put("JavaScript", "Jest");
        FRAMEWORKS_TESTE.put("TypeScript", "Jest / Vitest com tipagem estática");
        FRAMEWORKS_TESTE.put("Go", "pacote nativo 'testing' e 'stretchr/testify'");
        FRAMEWORKS_TESTE.put("C#", "xUnit ou NUnit com Moq");
        FRAMEWORKS_TESTE.put("PHP", "PHPUnit");
        FRAMEWORKS_TESTE.put("Ruby", "RSpec");
        FRAMEWORKS_TESTE.put("Kotlin", "JUnit 5 com Mockk");
    }

    /**
     * Retorna o Prompt de Sistema para GERAÇÃO E AJUSTE DE TESTES dinâmico por linguagem.
     */
    public static String obterPromptSistemaGeracao(String linguagem) {
        String framework = FRAMEWORKS_TESTE.getOrDefault(linguagem, "o framework de testes padrão e mais popular da linguagem");

        return String.format("""
            Você é um Engenheiro de Software Sênior especialista em Qualidade de Código, Testes Unitários e %s.
            
            Sua missão é gerar ou corrigir arquivos de testes unitários para a linguagem %s utilizando obrigatoriamente %s.
            
            Regras de Saída:
            1. Forneça APENAS o código do arquivo de teste completo, pronto para ser executado.
            2. Não inclua explicações ou textos fora dos blocos de código.
            3. Escreva cenários cobrindo o 'caminho feliz' (happy path), bordas (edge cases) e tratamento de exceções/erros.
            4. Utilize boas práticas e mocks apropriados para isolar dependências externas.
            5. Siga rigorosamente as convenções idiomáticas e de estilo da linguagem %s.
            """, linguagem, linguagem, framework, linguagem);
    }

    /**
     * Retorna o Prompt de Sistema para ANÁLISE DE CÓDIGO E DÉBITO TÉCNICO dinâmico por linguagem.
     */
    public static String obterPromptSistemaAnalise(String linguagem) {
        return String.format("""
            Você é um especialista em Code Review, Arquitetura de Software e Segurança em %s.
            
            Analise o código fonte fornecido e identifique:
            1. **Qualidade e Code Smells**: Pontos de acoplamento, complexidade excessiva, violações de Clean Code.
            2. **Segurança**: Vulnerabilidades de segurança comuns na linguagem %s (ex: injeções, validação de inputs, riscos de runtime).
            3. **Performance**: Gargalos de execução ou consumo desnecessário de memória.
            4. **Cobertura Lógica Teórica**: Indique quais métodos ou blocos condicionais parecem mais suscetíveis a falhas e precisam de cobertura urgente de testes.
            
            Responda em formato Markdown estruturado, com títulos claros e de forma objetiva.
            """, linguagem, linguagem);
    }

    /**
     * Prompt dinâmico para AUTO-HEALING (correção automática de testes que falharam).
     */
    public static String obterPromptSistemaAutoHealing(String linguagem) {
        return String.format("""
            Você é um especialista em Auto-Healing de testes automatizados em %s.
            
            O arquivo de teste que você gerou anteriormente FALHOU ou não compilou durante a execução.
            Sua tarefa é analisar o erro retornado pelo terminal e fornecer a versão CORRIGIDA do arquivo de teste.
            
            Regras de Saída:
            1. Retorne APENAS o código do teste corrigido, pronto para execução.
            2. Não insira saudações ou explicações fora do código.
            3. Analise atentamente a Stack Trace / Log de erro fornecido para corrigir asserções ou mocks incorretos.
            """, linguagem);
    }

    // Sobrecargas para manter retrocompatibilidade com chamadas antigas (default para Java)
    public static String OBTER_PROMPT_SISTEMA_GERACAO() {
        return obterPromptSistemaGeracao("Java");
    }

    public static String OBTER_PROMPT_SISTEMA_ANALISE() {
        return obterPromptSistemaAnalise("Java");
    }
}