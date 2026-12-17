package br.ufsm.codeanalyzer.analise;

import br.ufsm.codeanalyzer.execucao.CasoTeste;
import br.ufsm.codeanalyzer.execucao.Cobertura;
import br.ufsm.codeanalyzer.execucao.Situacao;
import br.ufsm.codeanalyzer.metricas.MetricasCodigo;
import br.ufsm.codeanalyzer.metricas.MetricasTestes;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Gera o pacote .zip de uma análise: os arquivos de teste (na mesma estrutura de pastas do
 * código enviado) e um RELATORIO.md com análise, resultado da execução, cobertura e explicações.
 */
public final class ExportadorRelatorio {

    private static final DateTimeFormatter DATA = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss")
            .withZone(ZoneId.systemDefault());

    private ExportadorRelatorio() {
    }

    public static byte[] zip(AnaliseDto analise) {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(bytes, StandardCharsets.UTF_8)) {
            adicionar(zip, "RELATORIO.md", relatorio(analise));
            Set<String> usados = new HashSet<>();
            for (AnaliseDto.Arquivo a : analise.arquivos()) {
                if (a.codigoTeste() == null || a.nomeArquivoTeste() == null) {
                    continue;
                }
                String diretorio = a.caminho().contains("/") ? a.caminho().substring(0, a.caminho().lastIndexOf('/') + 1) : "";
                String caminho = "testes/" + diretorio + a.nomeArquivoTeste();
                if (!usados.add(caminho)) {
                    caminho = "testes/" + diretorio + (a.indice() + 1) + "-" + a.nomeArquivoTeste();
                    usados.add(caminho);
                }
                adicionar(zip, caminho, a.codigoTeste());
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return bytes.toByteArray();
    }

    private static void adicionar(ZipOutputStream zip, String nome, String conteudo) throws IOException {
        zip.putNextEntry(new ZipEntry(nome));
        zip.write(conteudo.getBytes(StandardCharsets.UTF_8));
        zip.closeEntry();
    }

    public static String relatorio(AnaliseDto analise) {
        StringBuilder md = new StringBuilder();
        md.append("# Relatório de análise e testes gerados\n\n");
        md.append("- **Origem:** ").append(analise.origem()).append('\n');
        md.append("- **Modelo de IA:** ").append(analise.modeloIa()).append('\n');
        md.append("- **Criada em:** ").append(DATA.format(analise.criadaEm())).append('\n');
        md.append("- **Situação:** ").append(analise.status()).append('\n');
        if (analise.erro() != null) {
            md.append("- **Erro:** ").append(analise.erro()).append('\n');
        }

        md.append("\n## Resumo\n\n");
        md.append("| Arquivo | Resultado | Testes | Linhas | Ramos | Tentativas |\n");
        md.append("|---|---|---|---|---|---|\n");
        for (AnaliseDto.Arquivo a : analise.arquivos()) {
            AnaliseDto.Execucao e = a.execucao();
            Cobertura c = e == null ? null : e.cobertura();
            md.append("| `").append(a.caminho()).append("` | ")
                    .append(e == null ? (a.erro() != null ? "erro" : a.etapa().name().toLowerCase(Locale.ROOT)) : rotulo(e.situacao()))
                    .append(" | ").append(e == null || e.testesExecutados() == null ? "—"
                            : (e.testesExecutados() - valor(e.testesFalharam())) + "/" + e.testesExecutados() + " passaram")
                    .append(" | ").append(c == null ? "—" : pct(c.percentualLinhas()))
                    .append(" | ").append(c == null || c.totalRamos() == 0 ? "—" : pct(c.percentualRamos()))
                    .append(" | ").append(a.tentativas().isEmpty() ? "—" : a.tentativas().size())
                    .append(" |\n");
        }

        for (AnaliseDto.Arquivo a : analise.arquivos()) {
            md.append("\n---\n\n## `").append(a.caminho()).append("` (").append(a.linguagemNome()).append(")\n\n");
            if (a.erro() != null) {
                md.append("> **Erro:** ").append(a.erro()).append("\n\n");
            }
            if (a.nomeArquivoTeste() != null) {
                md.append("Arquivo de teste: `").append(a.nomeArquivoTeste()).append('`');
                if (a.ferramenta() != null) {
                    md.append(" — executado com ").append(a.ferramenta());
                }
                md.append("\n\n");
            }
            metricas(md, a.metricas(), a.metricasTestes());
            if (a.analise() != null) {
                md.append("### Análise do código\n\n").append(rebaixarTitulos(a.analise())).append("\n\n");
            }
            if (a.execucao() != null) {
                md.append("### Execução\n\n**").append(rotulo(a.execucao().situacao())).append(":** ")
                        .append(a.execucao().resumo()).append("\n\n");
                for (Tentativa t : a.tentativas()) {
                    md.append("- Tentativa ").append(t.numero()).append(": ").append(t.resumo()).append('\n');
                }
                if (!a.execucao().casos().isEmpty()) {
                    md.append("\n| Teste | Resultado | Duração |\n|---|---|---|\n");
                    for (CasoTeste caso : a.execucao().casos()) {
                        String nome = (caso.grupo().isEmpty() ? "" : caso.grupo() + " › ") + caso.nome();
                        md.append("| ").append(nome.replace("|", "\\|")).append(" | ").append(rotulo(caso.status()))
                                .append(" | ").append(caso.duracaoMs() == null ? "—"
                                        : String.format(Locale.ROOT, "%.1f ms", caso.duracaoMs()).replace('.', ','))
                                .append(" |\n");
                    }
                }
                Cobertura c = a.execucao().cobertura();
                if (c != null && !c.linhasNaoCobertas().isEmpty()) {
                    md.append("\nLinhas não cobertas: ").append(c.linhasNaoCobertas()).append('\n');
                }
                md.append('\n');
            }
            if (a.explicacao() != null) {
                md.append("### Explicação dos testes\n\n").append(rebaixarTitulos(a.explicacao())).append("\n\n");
            }
        }
        if (!analise.ignorados().isEmpty()) {
            md.append("\n---\n\n## Arquivos ignorados\n\n");
            analise.ignorados().forEach(i -> md.append("- ").append(i).append('\n'));
        }
        return md.toString();
    }

    private static void metricas(StringBuilder md, MetricasCodigo m, MetricasTestes t) {
        if (m == null) {
            return;
        }
        md.append("### Métricas\n\n| Métrica | Valor |\n|---|---|\n");
        linha(md, "Linhas de código", m.linhasCodigo() + " (de " + m.linhasTotais() + "; " + m.linhasComentario()
                + " de comentário, " + m.linhasEmBranco() + " em branco)");
        linha(md, "Funções", String.valueOf(m.funcoes().size()));
        linha(md, "Complexidade ciclomática", "média " + num(m.complexidadeMedia()) + ", máxima "
                + m.complexidadeMaxima() + ", total " + m.complexidadeTotal());
        linha(md, "Aninhamento máximo", String.valueOf(m.aninhamentoMaximo()));
        if (m.indiceManutenibilidade() != null) {
            linha(md, "Índice de manutenibilidade", num(m.indiceManutenibilidade()) + " de 100 ("
                    + faixaManutenibilidade(m.indiceManutenibilidade()) + ")");
        }
        MetricasCodigo.Halstead h = m.halstead();
        linha(md, "Halstead", "volume " + num(h.volume()) + ", dificuldade " + num(h.dificuldade())
                + ", bugs estimados " + num(h.bugsEstimados()));
        if (t != null) {
            linha(md, "Testes", t.linhasCodigo() + " linhas de código, " + t.assercoes() + " asserções");
        }
        if (!m.funcoes().isEmpty()) {
            md.append("\n| Função | Linha | Complexidade | Parâmetros | Aninhamento |\n|---|---|---|---|---|\n");
            m.funcoes().stream()
                    .sorted(Comparator.comparingInt(MetricasCodigo.Funcao::complexidade).reversed())
                    .limit(10)
                    .forEach(f -> md.append("| `").append(f.nome()).append("` | ").append(f.linhaInicio())
                            .append(" | ").append(f.complexidade()).append(" (").append(faixaComplexidade(f.complexidade()))
                            .append(") | ").append(f.parametros()).append(" | ").append(f.aninhamento()).append(" |\n"));
            if (m.funcoes().size() > 10) {
                md.append("\nAs 10 funções mais complexas de ").append(m.funcoes().size()).append(".\n");
            }
        }
        md.append('\n');
    }

    private static void linha(StringBuilder md, String nome, String valor) {
        md.append("| ").append(nome).append(" | ").append(valor).append(" |\n");
    }

    private static String num(double valor) {
        return (valor == Math.rint(valor) ? String.valueOf((long) valor) : String.valueOf(valor)).replace('.', ',');
    }

    static String faixaComplexidade(int complexidade) {
        if (complexidade <= 10) return "simples";
        if (complexidade <= 20) return "moderada";
        if (complexidade <= 50) return "alta";
        return "muito alta";
    }

    static String faixaManutenibilidade(double indice) {
        if (indice >= 20) return "boa";
        if (indice >= 10) return "moderada";
        return "baixa";
    }

    /** Os textos da IA usam "##"; dentro do relatório eles ficam abaixo de "###". */
    private static String rebaixarTitulos(String markdown) {
        return markdown.replaceAll("(?m)^(#{1,4}) ", "$1## ");
    }

    private static String pct(double valor) {
        return String.valueOf(valor).replace('.', ',') + "%";
    }

    private static int valor(Integer i) {
        return i == null ? 0 : i;
    }

    private static String rotulo(CasoTeste.Status s) {
        return switch (s) {
            case PASSOU -> "✅ passou";
            case FALHOU -> "❌ falhou";
            case ERRO -> "⚠️ erro";
            case IGNORADO -> "➖ ignorado";
        };
    }

    public static String rotulo(Situacao s) {
        return switch (s) {
            case APROVADO -> "✅ Aprovado";
            case REPROVADO -> "❌ Testes falhando";
            case ERRO_COMPILACAO -> "⚠️ Teste não compila";
            case FONTE_NAO_COMPILA -> "⚠️ Código não compila isoladamente";
            case TEMPO_ESGOTADO -> "⏱️ Tempo esgotado";
            case NAO_EXECUTADO -> "➖ Não executado";
        };
    }
}
