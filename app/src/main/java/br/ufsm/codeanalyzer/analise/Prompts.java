package br.ufsm.codeanalyzer.analise;

import br.ufsm.codeanalyzer.entrada.ArquivoFonte;
import br.ufsm.codeanalyzer.entrada.EntradaProjeto;
import br.ufsm.codeanalyzer.linguagem.ConvencoesTeste;
import br.ufsm.codeanalyzer.linguagem.Linguagem;

import java.util.Comparator;
import java.util.List;

/**
 * Prompts enviados à IA em cada etapa: análise, geração, correção (auto-healing) e explicação.
 */
public final class Prompts {

    /** Limite de caracteres de outros arquivos enviados como contexto (evita estourar o limite do modelo). */
    static final int MAX_CONTEXTO = 24_000;
    /** Limite de caracteres da saída do terminal enviada para correção. */
    static final int MAX_SAIDA_ERRO = 8_000;

    private Prompts() {
    }

    // ------------------------------------------------------------------ análise

    public static String sistemaAnalise(Linguagem linguagem) {
        return """
                Você é um especialista em revisão de código, arquitetura e segurança em %1$s.
                Analise o arquivo fornecido e responda em português do Brasil, em Markdown, com as seções:

                ## Resumo
                Uma ou duas frases sobre o que o código faz.
                ## Qualidade
                Code smells, complexidade, acoplamento e violações de boas práticas (cite métodos/linhas).
                ## Segurança
                Riscos como validação de entrada ausente, injeções, exceções não tratadas, uso inseguro de recursos.
                ## Desempenho
                Gargalos ou desperdícios relevantes (escreva "Nenhum problema relevante." se não houver).
                ## Prioridades de teste
                Lista ordenada por RISCO dos métodos/fluxos que mais precisam de testes, explicando o motivo.

                Seja objetivo (no máximo ~400 palavras). Não reescreva o código inteiro.
                """.formatted(linguagem.nome());
    }

    public static String usuarioAnalise(ArquivoFonte alvo) {
        return "Arquivo: " + alvo.caminho() + "\n\n" + bloco(alvo.linguagem(), alvo.conteudo());
    }

    // ------------------------------------------------------------------ geração

    public static String sistemaGeracao(Linguagem linguagem) {
        return """
                Você é um engenheiro de software sênior especialista em testes unitários em %1$s.
                Sua tarefa é escrever um arquivo de testes unitários usando %2$s.

                Regras:
                1. Priorize os comportamentos de maior risco apontados na análise e cubra: caminho feliz,
                   casos de borda (valores limite, vazio, nulo, negativos) e tratamento de erros/exceções.
                2. Teste o comportamento REAL do código. Não invente métodos, classes ou parâmetros que não existem.
                3. Testes devem ser determinísticos e independentes: sem rede, sem esperar entrada do teclado,
                   sem sleeps, sem depender de horário ou de aleatoriedade não controlada.
                4. Se o código lê da entrada padrão ou escreve na saída, redirecione-as dentro do teste.
                5. Acima de cada teste, escreva um comentário curto em português explicando O QUE ele verifica e POR QUÊ.
                6. Se identificar um provável bug, escreva o teste com o comportamento atual e explique o bug no comentário.
                7. Responda APENAS com um único bloco de código Markdown contendo o arquivo de teste completo.
                """.formatted(linguagem.nome(), linguagem.frameworkTeste());
    }

    public static String usuarioGeracao(ArquivoFonte alvo, EntradaProjeto projeto, String analise) {
        StringBuilder sb = new StringBuilder();
        sb.append("Arquivo a ser testado: ").append(alvo.caminho()).append("\n\n");
        sb.append(bloco(alvo.linguagem(), alvo.conteudo())).append("\n");
        sb.append("Instruções de estrutura:\n").append(ConvencoesTeste.instrucoes(alvo)).append("\n\n");
        String contexto = contexto(alvo, projeto.fontes());
        if (!contexto.isEmpty()) {
            sb.append("Outros arquivos do projeto (apenas para contexto, NÃO os teste):\n").append(contexto).append("\n");
        }
        if (analise != null && !analise.isBlank()) {
            sb.append("Análise prévia do código (use as prioridades de teste):\n").append(analise).append("\n");
        }
        return sb.toString();
    }

    // ------------------------------------------------------------------ auto-healing

    public static String sistemaCorrecao(Linguagem linguagem) {
        return """
                Você é um especialista em corrigir testes automatizados em %1$s que usam %2$s.
                O arquivo de teste abaixo falhou ao compilar ou ao executar. Analise a saída do terminal e
                devolva a versão CORRIGIDA do arquivo de teste completo.

                Regras:
                1. Você NÃO pode alterar o código testado; ajuste somente o teste.
                2. Corrija erros de compilação, imports, nomes de métodos e asserções que não refletem o
                   comportamento real do código.
                3. Se uma falha revela um bug real no código, mantenha um teste que documente o comportamento atual
                   e explique o bug em um comentário.
                4. Remova um teste apenas se for impossível torná-lo determinístico.
                5. Responda APENAS com um único bloco de código Markdown contendo o arquivo de teste completo.
                """.formatted(linguagem.nome(), linguagem.frameworkTeste());
    }

    public static String usuarioCorrecao(ArquivoFonte alvo, String codigoTeste, String saidaTerminal) {
        return "Código testado (" + alvo.caminho() + "):\n" + bloco(alvo.linguagem(), alvo.conteudo())
                + "\nArquivo de teste com problema:\n" + bloco(alvo.linguagem(), codigoTeste)
                + "\nInstruções de estrutura:\n" + ConvencoesTeste.instrucoes(alvo)
                + "\n\nSaída do terminal:\n```text\n" + ultimos(saidaTerminal, MAX_SAIDA_ERRO) + "\n```\n";
    }

    // ------------------------------------------------------------------ explicação

    public static String sistemaExplicacao() {
        return """
                Você explica testes unitários para desenvolvedores, em português do Brasil, de forma clara e auditável.
                Para CADA teste do arquivo, escreva em Markdown um item com:
                - **nome do teste**: o que é verificado, qual risco/regra do código ele protege e o resultado esperado.
                Ao final, inclua a seção "## Lacunas" com cenários importantes que ainda NÃO estão cobertos.
                Seja conciso e não repita o código.
                """;
    }

    public static String usuarioExplicacao(ArquivoFonte alvo, String codigoTeste, String resumoExecucao) {
        return "Código testado (" + alvo.caminho() + "):\n" + bloco(alvo.linguagem(), alvo.conteudo())
                + "\nArquivo de teste:\n" + bloco(alvo.linguagem(), codigoTeste)
                + (resumoExecucao == null ? "" : "\nResultado da execução: " + resumoExecucao + "\n");
    }

    // ------------------------------------------------------------------ auxiliares

    private static String bloco(Linguagem linguagem, String codigo) {
        return "```" + linguagem.id() + "\n" + codigo.strip() + "\n```\n";
    }

    /** Outros arquivos da mesma linguagem, priorizando os da mesma pasta, até {@link #MAX_CONTEXTO} caracteres. */
    static String contexto(ArquivoFonte alvo, List<ArquivoFonte> fontes) {
        StringBuilder sb = new StringBuilder();
        List<ArquivoFonte> candidatos = fontes.stream()
                .filter(f -> f.linguagem() == alvo.linguagem() && !f.caminho().equals(alvo.caminho()))
                .sorted(Comparator.comparing((ArquivoFonte f) -> !f.diretorio().equals(alvo.diretorio()))
                        .thenComparing(f -> f.conteudo().length()))
                .toList();
        for (int i = 0; i < candidatos.size(); i++) {
            ArquivoFonte f = candidatos.get(i);
            String trecho = "Arquivo: " + f.caminho() + "\n" + bloco(f.linguagem(), f.conteudo());
            if (sb.length() + trecho.length() > MAX_CONTEXTO) {
                sb.append("(mais ").append(candidatos.size() - i).append(" arquivo(s) omitido(s) por tamanho)\n");
                break;
            }
            sb.append(trecho);
        }
        return sb.toString();
    }

    private static String ultimos(String texto, int max) {
        if (texto == null) {
            return "";
        }
        return texto.length() <= max ? texto : "…(início omitido)\n" + texto.substring(texto.length() - max);
    }
}
