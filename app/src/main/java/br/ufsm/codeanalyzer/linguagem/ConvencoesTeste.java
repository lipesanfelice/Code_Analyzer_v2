package br.ufsm.codeanalyzer.linguagem;

import br.ufsm.codeanalyzer.entrada.ArquivoFonte;

import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Convenções de nome e localização dos arquivos de teste em cada linguagem. São usadas tanto
 * para instruir a IA quanto para gravar e executar os testes gerados.
 */
public final class ConvencoesTeste {

    private static final Pattern PACOTE_JAVA = Pattern.compile("(?m)^\\s*package\\s+([\\w.]+)\\s*;?");
    private static final Pattern PACOTE_GO = Pattern.compile("(?m)^\\s*package\\s+(\\w+)");
    private static final Pattern CLASSE_PUBLICA = Pattern.compile(
            "\\bpublic\\s+(?:(?:final|abstract)\\s+)*class\\s+([A-Za-z_$][\\w$]*)");
    private static final Pattern CLASSE = Pattern.compile("\\bclass\\s+([A-Za-z_$][\\w$]*)");

    private ConvencoesTeste() {
    }

    /** Pacote declarado em um arquivo Java/Kotlin ou Go, se houver. */
    public static Optional<String> pacote(String codigo, Linguagem linguagem) {
        Pattern p = linguagem == Linguagem.GO ? PACOTE_GO : PACOTE_JAVA;
        Matcher m = p.matcher(codigo);
        return m.find() ? Optional.of(m.group(1)) : Optional.empty();
    }

    /** Nome sugerido para a classe de teste Java/Kotlin (ex.: "ContaTest"). */
    public static String nomeClasseTeste(ArquivoFonte alvo) {
        return alvo.nomeSemExtensao() + "Test";
    }

    /**
     * Nome do arquivo de teste. Para Java/Kotlin respeita o nome da classe declarada no código
     * gerado (obrigatório para compilar); nas demais linguagens segue a convenção da ferramenta.
     */
    public static String nomeArquivoTeste(ArquivoFonte alvo, String codigoTeste) {
        String base = alvo.nomeSemExtensao();
        String ext = extensao(alvo);
        return switch (alvo.linguagem()) {
            case JAVA, KOTLIN -> nomeClasseDeclarada(codigoTeste).orElse(nomeClasseTeste(alvo)) + "." + ext;
            case PYTHON -> "test_" + base + ".py";
            case JAVASCRIPT, TYPESCRIPT -> base + ".test." + ext;
            case GO -> base + "_test.go";
            case CSHARP -> base + "Tests.cs";
            case PHP -> base + "Test.php";
            case RUBY -> base + "_spec.rb";
            case RUST -> base + "_tests.rs";
            case C -> "test_" + base + ".c";
            case CPP -> base + "_test." + ext;
        };
    }

    /** Instrução para a IA sobre onde o teste ficará e como importar o código. */
    public static String instrucoes(ArquivoFonte alvo) {
        String base = alvo.nomeSemExtensao();
        return switch (alvo.linguagem()) {
            case JAVA -> {
                String pacote = pacote(alvo.conteudo(), Linguagem.JAVA).orElse(null);
                yield "- Crie UMA classe pública chamada " + nomeClasseTeste(alvo)
                        + (pacote == null ? " no pacote padrão (sem declaração package)." : " no pacote " + pacote + " (mesmo pacote do código).")
                        + "\n- Bibliotecas disponíveis: JUnit 5 (org.junit.jupiter.api, org.junit.jupiter.params) e Mockito"
                        + " (org.mockito, incluindo MockitoExtension). Não use nenhuma outra (nem AssertJ ou Hamcrest)."
                        + "\n- Não chame System.exit e não leia do teclado; se o código fizer isso, teste apenas o restante."
                        + "\n- Use @DisplayName em português para descrever cada teste.";
            }
            case KOTLIN -> "- Crie a classe " + nomeClasseTeste(alvo) + " no mesmo pacote do código.";
            case PYTHON -> "- O arquivo de teste se chamará test_" + base + ".py e ficará na MESMA pasta do código."
                    + "\n- Importe o código com `import " + base + "` ou `from " + base + " import ...`."
                    + "\n- Use apenas pytest e a biblioteca padrão (unittest.mock é permitido).";
            case JAVASCRIPT -> "- O arquivo de teste se chamará " + base + ".test." + extensao(alvo) + " e ficará na MESMA pasta do código."
                    + "\n- Use `node:test` (describe/it/test) e `node:assert/strict`. Não use Jest, Mocha nem pacotes npm."
                    + "\n- Importe o código pelo caminho relativo ./" + alvo.nome()
                    + " usando o MESMO sistema de módulos do código (require/module.exports ou import/export).";
            case GO -> "- O arquivo se chamará " + base + "_test.go, na mesma pasta e no MESMO pacote ("
                    + pacote(alvo.conteudo(), Linguagem.GO).orElse("main") + ")."
                    + "\n- Use somente o pacote padrão `testing` (testes em tabela são bem-vindos).";
            default -> "- Siga a estrutura de projeto e as convenções de nomes mais comuns da linguagem.";
        };
    }

    private static String extensao(ArquivoFonte alvo) {
        String nome = alvo.nome();
        int ponto = nome.lastIndexOf('.');
        return ponto < 0 ? alvo.linguagem().extensaoPadrao() : nome.substring(ponto + 1);
    }

    private static Optional<String> nomeClasseDeclarada(String codigo) {
        if (codigo == null) {
            return Optional.empty();
        }
        Matcher publica = CLASSE_PUBLICA.matcher(codigo);
        if (publica.find()) {
            return Optional.of(publica.group(1));
        }
        Matcher qualquer = CLASSE.matcher(codigo);
        return qualquer.find() ? Optional.of(qualquer.group(1)) : Optional.empty();
    }
}
