package br.ufsm.codeanalyzer.metricas;

import br.ufsm.codeanalyzer.linguagem.Linguagem;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Calcula métricas de software (tamanho, complexidade ciclomática, aninhamento, Halstead e índice de
 * manutenibilidade) por análise léxica do código, sem compilá-lo e sem depender de ferramentas externas.
 *
 * <p>O código é primeiro "limpo": comentários viram espaços e o conteúdo das strings é apagado,
 * mantendo as posições, para que chaves, palavras e operadores dentro deles não sejam contados.
 * As funções são encontradas pelo cabeçalho antes de cada {@code {} (linguagens com chaves) ou
 * pela indentação (Python e Ruby). Os valores são aproximações, como os de ferramentas do tipo
 * lizard ou radon: a mesma regra é aplicada a todo código, o que permite comparar funções e arquivos.
 */
public final class CalculadoraMetricas {

    private CalculadoraMetricas() {
    }

    // ------------------------------------------------------------------ API

    public static MetricasCodigo calcular(String codigo, Linguagem linguagem) {
        Sintaxe sx = Sintaxe.de(linguagem);
        Limpo limpo = limpar(codigo, sx);
        List<Bruta> brutas = sx.indentacao ? funcoesPorIndentacao(limpo, sx) : funcoesPorChaves(limpo, sx);

        // Cada ponto de decisão conta só para a função mais interna que o contém
        int[] decisoesPorFuncao = new int[brutas.size()];
        int decisoesFora = 0;
        Matcher m = sx.decisoes.matcher(limpo.texto);
        while (m.find()) {
            int dono = maisInterna(brutas, m.start());
            if (dono < 0) {
                decisoesFora++;
            } else {
                decisoesPorFuncao[dono]++;
            }
        }

        List<MetricasCodigo.Funcao> funcoes = new ArrayList<>();
        int total = 0;
        int maxima = 0;
        int aninhamentoMaximo = 0;
        for (int i = 0; i < brutas.size(); i++) {
            Bruta b = brutas.get(i);
            int complexidade = 1 + decisoesPorFuncao[i];
            int linhaInicio = limpo.linhaDe(b.posNome) + 1;
            int linhaFim = limpo.linhaDe(Math.max(b.posNome, b.fim - 1)) + 1;
            int linhas = limpo.linhasDeCodigo(linhaInicio - 1, linhaFim - 1);
            double volumeFuncao = halstead(limpo, sx, limpo.inicioLinha[linhaInicio - 1], b.fim).volume();
            funcoes.add(new MetricasCodigo.Funcao(b.nome, linhaInicio, linhaFim, linhas, b.parametros, complexidade,
                    b.aninhamento, indice(volumeFuncao, complexidade, linhas)));
            total += complexidade;
            maxima = Math.max(maxima, complexidade);
            aninhamentoMaximo = Math.max(aninhamentoMaximo, b.aninhamento);
        }
        double media = funcoes.isEmpty() ? 0 : arredondar((double) total / funcoes.size(), 2);
        int complexidadeTotal = funcoes.isEmpty() ? 1 + decisoesFora : total + decisoesFora;

        MetricasCodigo.Halstead halstead = halstead(limpo, sx, 0, limpo.texto.length());
        int linhasCodigo = limpo.contar(Tipo.CODIGO);
        // Como no Visual Studio, o índice do arquivo é a média do índice das funções; aplicado ao arquivo
        // inteiro, a fórmula cai para zero em qualquer arquivo grande.
        Double indice = funcoes.isEmpty()
                ? indice(halstead.volume(), complexidadeTotal, linhasCodigo)
                : Double.valueOf(arredondar(funcoes.stream().map(MetricasCodigo.Funcao::indiceManutenibilidade)
                        .filter(Objects::nonNull).mapToDouble(Double::doubleValue).average().orElse(0), 1));
        return new MetricasCodigo(limpo.linhas.length, linhasCodigo, limpo.contar(Tipo.COMENTARIO),
                limpo.contar(Tipo.BRANCO), complexidadeTotal, media, maxima, aninhamentoMaximo, halstead, indice, funcoes);
    }

    /** Linhas de código e quantidade de verificações (asserções) de um arquivo de testes. */
    public static MetricasTestes calcularTestes(String codigo, Linguagem linguagem) {
        Limpo limpo = limpar(codigo, Sintaxe.de(linguagem));
        Matcher m = ASSERCOES.matcher(limpo.texto);
        int assercoes = 0;
        while (m.find()) {
            assercoes++;
        }
        return new MetricasTestes(limpo.contar(Tipo.CODIGO), assercoes);
    }

    private static final Pattern ASSERCOES = Pattern.compile(
            "\\b(?:assert\\w*|Assert\\.\\w+|expect|TEST_ASSERT\\w*|(?:ASSERT|EXPECT)_\\w+)\\s*[(!]"
                    + "|\\bassert\\b|\\bt\\.(?:Error|Errorf|Fatal|Fatalf)\\b|\\$this->assert\\w+\\s*\\("
                    + "|\\bshould\\w*\\b|\\bpytest\\.raises\\b");

    // ------------------------------------------------------------------ sintaxe por linguagem

    private record Sintaxe(
            List<String> comentarioLinha,
            List<String[]> comentarioBloco,
            String aspas,
            List<String> aspasTriplas,
            boolean docstrings,
            boolean caractereRust,
            boolean indentacao,
            boolean ruby,
            Pattern exigida,            // palavra obrigatória no cabeçalho (fn, func, fun, function); null = qualquer
            boolean setasJs,            // const f = (a) => { ... } e f: function () { ... }
            Pattern decisoes,
            Set<String> palavras,
            String interpolacao,        // abre código dentro de uma string: ${ (JS, Kotlin) ou #{ (Ruby); null = não há
            String aspasInterpoladas,   // aspas em que a interpolação vale
            boolean expressaoRegular) { // literais /.../ do JavaScript

        static Sintaxe de(Linguagem l) {
            List<String> barras = List.of("//");
            List<String[]> blocoC = List.<String[]>of(new String[] {"/*", "*/"});
            String baseC = "\\b(?:if|for|while|case|catch)\\b|&&|\\|\\||(?<=\\s)\\?(?=\\s)";
            return switch (l) {
                case PYTHON -> new Sintaxe(List.of("#"), List.of(), "\"'", List.of("\"\"\"", "'''"), true, false, true,
                        false, null, false,
                        Pattern.compile("\\b(?:if|elif|for|while|except|and|or|case)\\b"), PALAVRAS_PYTHON, null, "", false);
                case RUBY -> new Sintaxe(List.of("#"), List.of(), "\"'`", List.of(), false, false, true, true, null, false,
                        Pattern.compile("\\b(?:if|elsif|unless|while|until|for|when|rescue|and|or)\\b|&&|\\|\\||(?<=\\s)\\?(?=\\s)"),
                        PALAVRAS_RUBY, "#{", "\"`", false);
                case GO -> new Sintaxe(barras, blocoC, "\"'`", List.of(), false, false, false, false, exigir("func"), false,
                        Pattern.compile("\\b(?:if|for|case)\\b|&&|\\|\\|"), PALAVRAS_GO, null, "", false);
                case RUST -> new Sintaxe(barras, blocoC, "\"", List.of(), false, true, false, false, exigir("fn"), false,
                        Pattern.compile("\\b(?:if|for|while)\\b|(?<!\\b_\\s{0,4})=>|&&|\\|\\|"), PALAVRAS_RUST, null, "", false);
                case KOTLIN -> new Sintaxe(barras, blocoC, "\"'", List.of("\"\"\""), false, false, false, false, exigir("fun|constructor"),
                        false, Pattern.compile("(?m)\\b(?:if|for|while|catch)\\b|&&|\\|\\||\\?:"
                                + "|^(?![^\\n]*\\b(?:else|fun)\\b)[^{}:\\n]*[^{}:\\s][^{}:\\n]*->"), PALAVRAS_KOTLIN, "${", "\"", false);
                case PHP -> new Sintaxe(List.of("//", "#"), blocoC, "\"'`", List.of(), false, false, false, false, exigir("function"),
                        false, Pattern.compile(baseC + "|\\b(?:foreach|elseif|and|or)\\b|\\?\\?"), PALAVRAS_PHP, null, "", false);
                case JAVASCRIPT, TYPESCRIPT -> new Sintaxe(barras, blocoC, "\"'`", List.of(), false, false, false, false, null,
                        true, Pattern.compile(baseC + "|\\?\\?"), PALAVRAS_JS, "${", "`", true);
                case CSHARP -> new Sintaxe(barras, blocoC, "\"'", List.of("\"\"\""), false, false, false, false, null, true,
                        Pattern.compile(baseC + "|\\bforeach\\b|\\?\\?"), PALAVRAS_CSHARP, null, "", false);
                case JAVA -> new Sintaxe(barras, blocoC, "\"'", List.of("\"\"\""), false, false, false, false, null, false,
                        Pattern.compile(baseC), PALAVRAS_JAVA, null, "", false);
                case C, CPP -> new Sintaxe(barras, blocoC, "\"'", List.of(), false, false, false, false, null, false,
                        Pattern.compile(baseC), PALAVRAS_C, null, "", false);
            };
        }
    }

    private static Pattern exigir(String palavras) {
        return Pattern.compile("\\b(?:" + palavras + ")\\b");
    }

    private static Set<String> palavras(String lista) {
        return Set.of(lista.trim().split("\\s+"));
    }

    // Palavras reservadas (operadores de Halstead). Literais como true/false/null ficam de fora: são operandos.
    private static final Set<String> PALAVRAS_JAVA = palavras("""
            abstract assert boolean break byte case catch char class const continue default do double else enum
            extends final finally float for goto if implements import instanceof int interface long native new package
            private protected public return short static strictfp super switch synchronized this throw throws transient
            try void volatile while var record yield sealed permits""");
    private static final Set<String> PALAVRAS_KOTLIN = palavras("""
            as break class continue do else for fun if in interface is object package return super this throw try
            typealias typeof val var when while by catch constructor finally get import init set where abstract
            data enum final inner internal lateinit open override private protected public sealed suspend companion""");
    private static final Set<String> PALAVRAS_PYTHON = palavras("""
            and as assert async await break class continue def del elif else except finally for from global if import
            in is lambda nonlocal not or pass raise return try while with yield match case""");
    private static final Set<String> PALAVRAS_JS = palavras("""
            break case catch class const continue debugger default delete do else export extends finally for function
            if import in instanceof let new return super switch this throw try typeof var void while with yield async
            await of static get set interface type enum implements private protected public readonly abstract
            declare namespace keyof as is""");
    private static final Set<String> PALAVRAS_GO = palavras("""
            break case chan const continue default defer else fallthrough for func go goto if import interface map
            package range return select struct switch type var""");
    private static final Set<String> PALAVRAS_CSHARP = palavras("""
            abstract as base bool break byte case catch char checked class const continue decimal default delegate do
            double else enum event explicit extern finally fixed float for foreach goto if implicit in int interface
            internal is lock long namespace new object operator out override params private protected public readonly
            ref return sbyte sealed short sizeof stackalloc static string struct switch this throw try typeof uint
            ulong unchecked unsafe ushort using virtual void volatile while var async await record get set""");
    private static final Set<String> PALAVRAS_PHP = palavras("""
            abstract and array as break callable case catch class clone const continue declare default do echo else
            elseif empty enddeclare endfor endforeach endif endswitch endwhile extends final finally fn for foreach
            function global goto if implements include include_once instanceof insteadof interface isset list match
            namespace new or print private protected public readonly require require_once return static switch throw
            trait try unset use var while xor yield""");
    private static final Set<String> PALAVRAS_RUBY = palavras("""
            alias and begin break case class def defined do else elsif end ensure for if in module next not or redo
            rescue retry return self super then undef unless until when while yield""");
    private static final Set<String> PALAVRAS_RUST = palavras("""
            as async await break const continue crate dyn else enum extern fn for if impl in let loop match mod move
            mut pub ref return self Self static struct super trait type unsafe use where while""");
    private static final Set<String> PALAVRAS_C = palavras("""
            auto break case char const continue default do double else enum extern float for goto if inline int long
            register restrict return short signed sizeof static struct switch typedef union unsigned void volatile while
            bool catch class delete friend namespace new operator private protected public template this throw try
            typename using virtual override final constexpr noexcept nullptr_t""");

    /** Palavras que nunca são nome de função (estruturas de controle e afins). */
    private static final Set<String> NAO_SAO_FUNCOES = palavras("""
            if else for while do switch case catch try finally foreach using lock synchronized return new throw
            sizeof typeof await yield with match loop unless until when elif fn func fun function def assert import
            defer go select""");

    /** Cabeçalhos que começam com estas palavras são blocos de controle, não funções. */
    private static final Set<String> CONTROLE = palavras("""
            if else for while do switch case catch try finally foreach using lock synchronized return new throw
            match loop unless until when elif defer go select import await yield with unsafe""");

    private static final Pattern DECLARACAO_DE_TIPO = Pattern.compile(
            "\\b(?:class|interface|enum|struct|union|namespace|impl|trait|object|record|module|extension|protocol)\\b");

    // ------------------------------------------------------------------ limpeza

    private enum Tipo { CODIGO, COMENTARIO, BRANCO }

    /** Código sem comentários e sem o conteúdo das strings, com as mesmas posições do original. */
    private static final class Limpo {
        final String texto;
        final Tipo[] linhas;
        final int[] inicioLinha;
        final Map<Integer, Literal> strings;   // posição da aspa de abertura -> literal (operando de Halstead)

        Limpo(String texto, Tipo[] linhas, int[] inicioLinha, Map<Integer, Literal> strings) {
            this.texto = texto;
            this.linhas = linhas;
            this.inicioLinha = inicioLinha;
            this.strings = strings;
        }

        int linhaDe(int pos) {
            int i = Arrays.binarySearch(inicioLinha, pos);
            int linha = i >= 0 ? i : -i - 2;
            return Math.max(0, Math.min(linha, linhas.length - 1));
        }

        int contar(Tipo tipo) {
            int n = 0;
            for (Tipo t : linhas) {
                if (t == tipo) n++;
            }
            return n;
        }

        int linhasDeCodigo(int de, int ate) {
            int n = 0;
            for (int i = Math.max(0, de); i <= Math.min(ate, linhas.length - 1); i++) {
                if (linhas[i] == Tipo.CODIGO) n++;
            }
            return n;
        }

        String linha(int i) {
            int fim = i + 1 < inicioLinha.length ? inicioLinha[i + 1] - 1 : texto.length();
            return texto.substring(inicioLinha[i], Math.max(inicioLinha[i], fim));
        }
    }

    private record Literal(String conteudo, int fim) {
    }

    private static Limpo limpar(String s, Sintaxe sx) {
        return new Limpador(s, sx).executar();
    }

    /**
     * Percorre o código uma vez, separando código, comentários e strings, sem mudar as posições
     * (comentários viram espaços e o conteúdo das strings também). As interpolações (`${...}` em
     * JavaScript e Kotlin, "#{...}" em Ruby) continuam sendo código, inclusive com strings dentro.
     */
    private static final class Limpador {
        private static final Set<String> ANTES_DE_REGEX = Set.of("return", "typeof", "case", "in", "of", "delete",
                "void", "throw", "new", "else", "do", "yield", "await");

        private final String s;
        private final Sintaxe sx;
        private final int n;
        private final StringBuilder out;
        private final List<Integer> inicios = new ArrayList<>();
        private final boolean[] codigo;
        private final boolean[] comentario;
        private final Map<Integer, Literal> strings = new HashMap<>();
        private int linha;
        private int inicioLinhaOut;
        private int i;

        Limpador(String s, Sintaxe sx) {
            this.s = s;
            this.sx = sx;
            this.n = s.length();
            this.out = new StringBuilder(n);
            inicios.add(0);
            for (int k = 0; k < n; k++) {
                if (s.charAt(k) == '\n') inicios.add(k + 1);
            }
            // Uma quebra de linha no fim do arquivo não abre uma linha nova
            if (n > 0 && s.charAt(n - 1) == '\n') inicios.remove(inicios.size() - 1);
            codigo = new boolean[inicios.size() + 1];
            comentario = new boolean[codigo.length];
        }

        Limpo executar() {
            codigo(false);
            int totalLinhas = n == 0 ? 0 : inicios.size();
            Tipo[] tipos = new Tipo[totalLinhas];
            for (int k = 0; k < totalLinhas; k++) {
                tipos[k] = codigo[k] ? Tipo.CODIGO : comentario[k] ? Tipo.COMENTARIO : Tipo.BRANCO;
            }
            int[] inicioLinha = totalLinhas == 0 ? new int[] {0} : inicios.stream().mapToInt(Integer::intValue).toArray();
            return new Limpo(out.toString(), tipos, inicioLinha, strings);
        }

        private void quebra() {
            out.append('\n');
            linha = Math.min(linha + 1, codigo.length - 1);
            inicioLinhaOut = out.length();
            i++;
        }

        /** Código até o fim do arquivo ou, dentro de uma interpolação, até a chave que a fecha. */
        private void codigo(boolean ateFecharChave) {
            int chaves = 0;
            while (i < n) {
                char c = s.charAt(i);
                if (c == '\n') {
                    quebra();
                    continue;
                }
                if (ateFecharChave) {
                    if (c == '{') chaves++;
                    else if (c == '}' && chaves-- == 0) return;
                }
                if (comecaCom(s, i, sx.comentarioLinha) != null) {
                    while (i < n && s.charAt(i) != '\n') {
                        if (!Character.isWhitespace(s.charAt(i))) comentario[linha] = true;
                        out.append(' ');
                        i++;
                    }
                    continue;
                }
                String[] bloco = blocoEm(s, i, sx.comentarioBloco);
                if (bloco != null) {
                    int fim = s.indexOf(bloco[1], i + bloco[0].length());
                    fim = fim < 0 ? n : fim + bloco[1].length();
                    while (i < fim) {
                        char d = s.charAt(i);
                        if (d == '\n') {
                            quebra();
                        } else {
                            if (!Character.isWhitespace(d)) comentario[linha] = true;
                            out.append(' ');
                            i++;
                        }
                    }
                    continue;
                }
                String tripla = comecaCom(s, i, sx.aspasTriplas);
                if (tripla != null || sx.aspas.indexOf(c) >= 0) {
                    if (c == '\'' && sx.caractereRust && !caractereRust(s, i)) {
                        codigo[linha] = true;           // tempo de vida ('a): não é string
                        out.append(c);
                        i++;
                        continue;
                    }
                    string(tripla != null ? tripla : String.valueOf(c));
                    continue;
                }
                if (c == '/' && sx.expressaoRegular && iniciaExpressaoRegular()) {
                    expressaoRegular();
                    continue;
                }
                if (!Character.isWhitespace(c)) codigo[linha] = true;
                out.append(c);
                i++;
            }
        }

        private void string(String delim) {
            boolean docstring = delim.length() == 3 && sx.docstrings && out.substring(inicioLinhaOut).isBlank();
            boolean escapa = !delim.equals("`");
            boolean quebraTermina = delim.length() == 1 && !delim.equals("`");
            boolean interpola = sx.interpolacao != null && sx.aspasInterpoladas.contains(delim.substring(0, 1));
            int abertura = out.length();
            int fimLiteral = -1;   // com interpolação, Halstead lê só até ela e segue contando o código de dentro
            StringBuilder conteudo = new StringBuilder();
            for (int k = 0; k < delim.length(); k++) {
                marcar(docstring, s.charAt(i));
                out.append(k == 0 && !docstring ? '"' : ' ');
                i++;
            }
            while (i < n) {
                char d = s.charAt(i);
                if (escapa && d == '\\' && i + 1 < n && s.charAt(i + 1) != '\n') {
                    conteudo.append(d).append(s.charAt(i + 1));
                    marcar(docstring, d);
                    out.append("  ");
                    i += 2;
                    continue;
                }
                if (d == '\n') {
                    if (quebraTermina) break;           // string não terminada
                    quebra();
                    conteudo.append('\n');
                    continue;
                }
                if (s.startsWith(delim, i)) {
                    for (int k = 0; k < delim.length(); k++) {
                        marcar(docstring, s.charAt(i));
                        out.append(!docstring && k == delim.length() - 1 ? '"' : ' ');
                        i++;
                    }
                    break;
                }
                if (interpola && s.startsWith(sx.interpolacao, i)) {
                    codigo[linha] = true;
                    if (fimLiteral < 0) fimLiteral = out.length();
                    out.append(" ".repeat(sx.interpolacao.length()));
                    i += sx.interpolacao.length();
                    codigo(true);
                    if (i < n) {                        // a chave que fecha a interpolação
                        out.append(' ');
                        i++;
                    }
                    continue;
                }
                marcar(docstring, d);
                conteudo.append(d);
                out.append(' ');
                i++;
            }
            if (!docstring) {
                strings.put(abertura, new Literal(conteudo.toString(), fimLiteral >= 0 ? fimLiteral : out.length()));
            }
        }

        private void marcar(boolean docstring, char c) {
            if (!docstring) codigo[linha] = true;
            else if (!Character.isWhitespace(c)) comentario[linha] = true;
        }

        /** Uma barra começa uma expressão regular quando não pode ser divisão: depois de ( , = : ! return etc. */
        private boolean iniciaExpressaoRegular() {
            if (i + 1 < n && (s.charAt(i + 1) == '/' || s.charAt(i + 1) == '*')) return false;
            int k = out.length() - 1;
            while (k >= 0 && Character.isWhitespace(out.charAt(k))) k--;
            if (k < 0) return true;
            if ("(,=:[!&|?{};+-*%<>~^".indexOf(out.charAt(k)) >= 0) return true;
            int fim = k + 1;
            while (k >= 0 && Character.isLetter(out.charAt(k))) k--;
            return ANTES_DE_REGEX.contains(out.substring(k + 1, fim));
        }

        private void expressaoRegular() {
            int abertura = out.length();
            int inicio = i;
            codigo[linha] = true;
            out.append('"');
            i++;
            boolean classe = false;
            while (i < n && s.charAt(i) != '\n') {
                char d = s.charAt(i);
                if (d == '\\' && i + 1 < n && s.charAt(i + 1) != '\n') {
                    out.append("  ");
                    i += 2;
                    continue;
                }
                if (d == '/' && !classe) break;
                if (d == '[') classe = true;
                else if (d == ']') classe = false;
                out.append(' ');
                i++;
            }
            if (i < n && s.charAt(i) == '/') {
                out.append('"');
                i++;
            }
            strings.put(abertura, new Literal(s.substring(inicio, i), out.length()));
        }
    }

    private static String comecaCom(String s, int i, List<String> opcoes) {
        for (String o : opcoes) {
            if (s.startsWith(o, i)) return o;
        }
        return null;
    }

    private static String[] blocoEm(String s, int i, List<String[]> blocos) {
        for (String[] b : blocos) {
            if (s.startsWith(b[0], i)) return b;
        }
        return null;
    }

    /** Em Rust, 'x' e '\n' são caracteres; 'a sozinho é um tempo de vida. */
    private static boolean caractereRust(String s, int i) {
        if (i + 2 < s.length() && s.charAt(i + 1) != '\\' && s.charAt(i + 2) == '\'') return true;
        if (i + 1 < s.length() && s.charAt(i + 1) == '\\') {
            int fim = s.indexOf('\'', i + 2);
            return fim > 0 && fim - i <= 10;
        }
        return false;
    }

    // ------------------------------------------------------------------ funções

    /** Função encontrada, antes de calcular a complexidade. {@code inicio}/{@code fim}: corpo, para as decisões. */
    private record Bruta(String nome, int posNome, int inicio, int fim, int parametros, int aninhamento) {
    }

    private static int maisInterna(List<Bruta> funcoes, int pos) {
        int dono = -1;
        int tamanho = Integer.MAX_VALUE;
        for (int i = 0; i < funcoes.size(); i++) {
            Bruta f = funcoes.get(i);
            if (pos >= f.inicio && pos < f.fim && f.fim - f.inicio < tamanho) {
                dono = i;
                tamanho = f.fim - f.inicio;
            }
        }
        return dono;
    }

    private static List<Bruta> funcoesPorChaves(Limpo limpo, Sintaxe sx) {
        String t = limpo.texto;
        int n = t.length();
        // Pares de chaves
        int[] par = new int[n];
        int[] abertura = new int[n];
        Arrays.fill(abertura, -1);
        Deque<Integer> pilha = new ArrayDeque<>();
        List<Integer> aberturas = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            char c = t.charAt(i);
            if (c == '{') {
                pilha.push(i);
                aberturas.add(i);
            } else if (c == '}' && !pilha.isEmpty()) {
                int a = pilha.pop();
                par[a] = i;
                abertura[i] = a;
            }
        }
        while (!pilha.isEmpty()) par[pilha.pop()] = n - 1;

        List<Bruta> funcoes = new ArrayList<>();
        for (int abre : aberturas) {
            int inicioCabecalho = inicioDoCabecalho(t, abre, abertura);
            Cabecalho cab = cabecalho(t, inicioCabecalho, abre);
            if (cab == null) continue;
            String[] nomeParams = identificarFuncao(cab.texto, sx);
            if (nomeParams == null) continue;
            int posNome = cab.inicio + Math.max(0, cab.texto.indexOf(nomeParams[2]));
            int fecha = par[abre];
            funcoes.add(new Bruta(nomeParams[0], posNome, abre, fecha + 1, contarParametros(nomeParams[1]),
                    aninhamentoChaves(t, abre, fecha)));
        }
        return funcoes;
    }

    private record Cabecalho(String texto, int inicio) {
    }

    /**
     * Volta da chave até o último ; { } que encerra a instrução anterior. Chaves e ; dentro dos
     * parênteses da assinatura (desestruturação, tipos de objeto, for) ou de um genérico
     * ({@code <T extends { id: number }>}) fazem parte do cabeçalho.
     */
    private static int inicioDoCabecalho(String t, int abre, int[] abertura) {
        int profundidade = 0;
        int i = abre - 1;
        while (i >= 0) {
            char c = t.charAt(i);
            if (c == ')') {
                profundidade++;
            } else if (c == '(') {
                // Sem par: a chave está dentro de uma chamada; o cabeçalho fica desbalanceado e é descartado
                if (profundidade > 0) profundidade--;
            } else if (c == '}' && abertura[i] >= 0 && (profundidade > 0 || seguidoDe(t, i + 1, '>'))) {
                i = abertura[i] - 1;                     // pula o bloco { ... } inteiro
                continue;
            } else if (c == ';' && profundidade > 0) {
                // ; dentro de parênteses: cabeçalho de for
            } else if (";{}".indexOf(c) >= 0) {
                break;
            }
            i--;
        }
        return i + 1;
    }

    private static boolean seguidoDe(String t, int de, char esperado) {
        int k = de;
        while (k < t.length() && Character.isWhitespace(t.charAt(k))) k++;
        return k < t.length() && t.charAt(k) == esperado;
    }

    /**
     * Do trecho entre o último ; { } e a chave, fica só a declaração: as últimas linhas até os parênteses
     * fecharem (assinaturas quebradas em várias linhas e continuações como "throws", ":" ou "->").
     */
    private static Cabecalho cabecalho(String t, int de, int ate) {
        String trecho = t.substring(de, ate);
        String[] linhas = trecho.split("\n", -1);
        int ultima = linhas.length - 1;
        while (ultima >= 0 && linhas[ultima].isBlank()) ultima--;
        if (ultima < 0) return null;
        int primeira = ultima;
        while (primeira > 0) {
            String atual = String.join("\n", Arrays.copyOfRange(linhas, primeira, ultima + 1));
            String inicioAtual = linhas[primeira].strip();
            String anterior = linhas[primeira - 1].strip();
            boolean continua = saldoParenteses(atual) < 0
                    || inicioAtual.matches("^(?::|,|\\.|->|=>|throws\\b|where\\b|const\\b|noexcept\\b|override\\b|final\\b|&&|\\|\\||\\)).*")
                    || anterior.matches(".*(?:\\(|,|=|&&|\\|\\||->|=>|:)$")
                    || anterior.isEmpty() && saldoParenteses(atual) < 0;
            if (!continua) break;
            primeira--;
        }
        int deslocamento = 0;
        for (int k = 0; k < primeira; k++) deslocamento += linhas[k].length() + 1;
        String texto = String.join("\n", Arrays.copyOfRange(linhas, primeira, ultima + 1));
        int inicioTexto = de + deslocamento;
        int espacos = texto.length() - texto.stripLeading().length();
        return new Cabecalho(texto.strip(), inicioTexto + espacos);
    }

    private static int saldoParenteses(String s) {
        int saldo = 0;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '(') saldo++;
            else if (c == ')') saldo--;
        }
        return saldo;
    }

    private static final Pattern JS_FUNCAO_NOMEADA = Pattern.compile(
            "(?:^|[\\s,{(])([A-Za-z_$][\\w$]*)\\s*[:=]\\s*(?:async\\s+)?function\\b\\s*\\*?\\s*[\\w$]*\\s*\\(");
    private static final Pattern JS_SETA_NOMEADA = Pattern.compile(
            "(?:^|[\\s,{(])([A-Za-z_$][\\w$]*)\\s*(?::[^=]*)?=\\s*(?:async\\s*)?(\\([^()]*\\)|[A-Za-z_$][\\w$]*)\\s*(?::[^=]+)?=>$");

    /** Devolve {nome, parâmetros, texto do nome no cabeçalho}, ou null se o bloco não é uma função. */
    private static String[] identificarFuncao(String cab, Sintaxe sx) {
        if (cab.isEmpty()) return null;
        if (CONTROLE.contains(cab.split("[^\\w$@#~]+", 2)[0])) return null;
        if (sx.setasJs) {
            Matcher seta = JS_SETA_NOMEADA.matcher(cab);
            if (seta.find()) {
                String p = seta.group(2);
                return new String[] {seta.group(1), p.startsWith("(") ? p.substring(1, p.length() - 1) : p, seta.group(1)};
            }
            Matcher fn = JS_FUNCAO_NOMEADA.matcher(cab);
            if (fn.find()) {
                int abre = cab.indexOf('(', fn.end() - 1);
                int fecha = fecharParenteses(cab, abre);
                if (fecha < 0) return null;
                return new String[] {fn.group(1), cab.substring(abre + 1, fecha), fn.group(1)};
            }
        }
        if (cab.endsWith("=>") || cab.endsWith("->")) return null;   // lambda anônima: faz parte da função de fora
        if (saldoParenteses(cab) != 0) return null;                  // a chave está dentro de uma chamada (callback)
        if (sx.exigida != null) {
            if (!sx.exigida.matcher(cab).find()) return null;
        } else {
            int primeiroParenteses = cab.indexOf('(');
            Matcher tipo = DECLARACAO_DE_TIPO.matcher(cab);
            if (tipo.find() && (primeiroParenteses < 0 || tipo.start() < primeiroParenteses)) return null;   // class, struct...
        }
        // Primeiro grupo de parênteses precedido por um nome válido
        int profundidade = 0;
        for (int i = 0; i < cab.length(); i++) {
            char c = cab.charAt(i);
            if (c == '(') {
                if (profundidade == 0) {
                    String[] r = nomeAntes(cab, i);
                    if (r != null) {
                        if (atribuicaoAntes(cab, i)) return null;
                        int fecha = fecharParenteses(cab, i);
                        if (fecha < 0) return null;
                        return new String[] {r[0], cab.substring(i + 1, fecha), r[1]};
                    }
                }
                profundidade++;
            } else if (c == ')') {
                profundidade--;
            }
        }
        return null;
    }

    /** Nome (com qualificação Classe::) antes do parêntese, ou null se não for um nome de função. */
    private static String[] nomeAntes(String cab, int parenteses) {
        int j = parenteses - 1;
        while (j >= 0 && Character.isWhitespace(cab.charAt(j))) j--;
        if (j >= 0 && cab.charAt(j) == '>') {          // genéricos: nome<T>(
            int saldo = 0;
            for (; j >= 0; j--) {
                char c = cab.charAt(j);
                if (c == '>') saldo++;
                else if (c == '<' && --saldo == 0) break;
            }
            if (j < 0) return null;                    // o "<" ficou fora do cabeçalho
            j--;
            while (j >= 0 && Character.isWhitespace(cab.charAt(j))) j--;
        }
        int fim = j + 1;
        while (j >= 0 && (Character.isLetterOrDigit(cab.charAt(j)) || cab.charAt(j) == '_' || cab.charAt(j) == '$')) j--;
        String nome = cab.substring(j + 1, fim);
        if (nome.isEmpty() || Character.isDigit(nome.charAt(0)) || NAO_SAO_FUNCOES.contains(nome)) return null;
        if (j >= 0 && cab.charAt(j) == '@') return null;                    // anotação
        String antes = cab.substring(0, j + 1).stripTrailing();
        if (antes.endsWith("new") || antes.endsWith("return") || antes.endsWith("throw")) return null;
        String texto = nome;
        int k = j;
        if (k >= 0 && cab.charAt(k) == '~') {                               // destrutor C++
            nome = "~" + nome;
            texto = nome;
            k--;
        }
        while (k >= 1 && cab.charAt(k) == ':' && cab.charAt(k - 1) == ':') {  // Classe::metodo
            int fimQualificador = k - 1;
            int q = fimQualificador - 1;
            while (q >= 0 && (Character.isLetterOrDigit(cab.charAt(q)) || cab.charAt(q) == '_')) q--;
            if (q + 1 == fimQualificador) break;
            nome = cab.substring(q + 1, fimQualificador) + "::" + nome;
            texto = nome;
            k = q;
        }
        return new String[] {nome, texto};
    }

    /** Há um "=" de atribuição (não ==, =>, <=, >=, !=) fora de parênteses antes da posição? */
    private static boolean atribuicaoAntes(String cab, int pos) {
        int profundidade = 0;
        for (int i = 0; i < pos; i++) {
            char c = cab.charAt(i);
            if (c == '(') {
                profundidade++;
            } else if (c == ')') {
                profundidade--;
            } else if (c == '=' && profundidade == 0) {
                char antes = i > 0 ? cab.charAt(i - 1) : ' ';
                char depois = i + 1 < cab.length() ? cab.charAt(i + 1) : ' ';
                if (depois != '=' && depois != '>' && "=!<>+-*/%&|^:".indexOf(antes) < 0) return true;
            }
        }
        return false;
    }

    private static int fecharParenteses(String s, int abre) {
        int saldo = 0;
        for (int i = abre; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '(') saldo++;
            else if (c == ')' && --saldo == 0) return i;
        }
        return -1;
    }

    private static int contarParametros(String params) {
        String p = params.strip();
        if (p.isEmpty() || p.equals("void")) return 0;
        int n = 0;
        int profundidade = 0;
        StringBuilder atual = new StringBuilder();
        List<String> partes = new ArrayList<>();
        for (char c : p.toCharArray()) {
            if ("([{<".indexOf(c) >= 0) profundidade++;
            if (")]}>".indexOf(c) >= 0) profundidade--;
            if (c == ',' && profundidade <= 0) {
                partes.add(atual.toString());
                atual.setLength(0);
            } else {
                atual.append(c);
            }
        }
        partes.add(atual.toString());
        for (String parte : partes) {
            String x = parte.strip();
            if (x.isEmpty() || x.matches("(?:&\\s*)?(?:mut\\s+)?self|this|cls")) continue;
            n++;
        }
        return n;
    }

    private static int aninhamentoChaves(String t, int abre, int fecha) {
        int profundidade = 0;
        int maximo = 0;
        for (int i = abre + 1; i < fecha; i++) {
            char c = t.charAt(i);
            if (c == '{') maximo = Math.max(maximo, ++profundidade);
            else if (c == '}') profundidade--;
        }
        return maximo;
    }

    private static final Pattern DEF_PYTHON = Pattern.compile("^([ \\t]*)(?:async\\s+)?def\\s+([A-Za-z_]\\w*)\\s*\\(");
    private static final Pattern DEF_RUBY = Pattern.compile("^([ \\t]*)def\\s+(?:self\\.)?([A-Za-z_]\\w*[?!=]?)\\s*(\\()?(.*)$");

    private static List<Bruta> funcoesPorIndentacao(Limpo limpo, Sintaxe sx) {
        List<Bruta> funcoes = new ArrayList<>();
        int total = limpo.linhas.length;
        for (int l = 0; l < total; l++) {
            String linha = limpo.linha(l);
            Matcher m = (sx.ruby ? DEF_RUBY : DEF_PYTHON).matcher(linha);
            if (!m.find()) continue;
            int recuo = largura(m.group(1));
            int posNome = limpo.inicioLinha[l] + m.start(2);
            String params;
            int linhaCabecalho = l;
            if (!sx.ruby || m.group(3) != null) {
                int abre = limpo.inicioLinha[l] + (sx.ruby ? m.start(3) : m.end() - 1);
                int fecha = fecharParenteses(limpo.texto, abre);
                if (fecha < 0) fecha = limpo.texto.length() - 1;
                params = limpo.texto.substring(abre + 1, Math.max(abre + 1, fecha));
                linhaCabecalho = limpo.linhaDe(fecha);
            } else {
                params = m.group(4);
            }
            int ultima = linhaCabecalho;
            if (sx.ruby) {
                ultima = total - 1;
                for (int k = linhaCabecalho + 1; k < total; k++) {
                    String lk = limpo.linha(k);
                    if (!lk.isBlank() && largura(lk) <= recuo && lk.strip().matches("end\\b.*")) {
                        ultima = k;
                        break;
                    }
                }
            } else {
                for (int k = linhaCabecalho + 1; k < total; k++) {
                    String lk = limpo.linha(k);
                    if (lk.isBlank()) continue;
                    if (largura(lk) <= recuo) break;
                    ultima = k;
                }
            }
            int inicio = limpo.inicioLinha[l];
            int fim = ultima + 1 < limpo.inicioLinha.length ? limpo.inicioLinha[ultima + 1] : limpo.texto.length();
            funcoes.add(new Bruta(m.group(2), posNome, inicio + m.start(2), fim, contarParametros(params),
                    aninhamentoIndentacao(limpo, linhaCabecalho + 1, sx.ruby ? ultima - 1 : ultima)));
        }
        return funcoes;
    }

    private static int largura(String linha) {
        int w = 0;
        for (char c : linha.toCharArray()) {
            if (c == ' ') w++;
            else if (c == '\t') w = (w / 8 + 1) * 8;
            else break;
        }
        return w;
    }

    private static int aninhamentoIndentacao(Limpo limpo, int de, int ate) {
        Deque<Integer> niveis = new ArrayDeque<>();
        int maximo = 0;
        for (int k = de; k <= ate && k < limpo.linhas.length; k++) {
            String lk = limpo.linha(k);
            if (lk.isBlank()) continue;
            int w = largura(lk);
            while (!niveis.isEmpty() && niveis.peek() > w) niveis.pop();
            if (niveis.isEmpty() || w > niveis.peek()) niveis.push(w);
            maximo = Math.max(maximo, niveis.size() - 1);
        }
        return maximo;
    }

    // ------------------------------------------------------------------ Halstead

    private static final List<String> SIMBOLOS = List.of(
            ">>>=", "<<=", ">>=", "===", "!==", "**=", "...", "->", "=>", "::", "==", "!=", "<=", ">=", "&&", "||",
            "++", "--", "+=", "-=", "*=", "/=", "%=", "&=", "|=", "^=", "<<", ">>", "**", "?.", "??", ":=", "?:");

    /** Índice de manutenibilidade (fórmula do Visual Studio), de 0 a 100; null quando não há código. */
    private static Double indice(double volume, int complexidade, int linhasCodigo) {
        if (linhasCodigo <= 0) return null;
        double mi = (171 - 5.2 * Math.log(Math.max(volume, 1)) - 0.23 * complexidade - 16.2 * Math.log(linhasCodigo))
                * 100 / 171;
        return arredondar(Math.max(0, Math.min(100, mi)), 1);
    }

    /** Halstead do trecho [de, ate) do texto limpo. */
    private static MetricasCodigo.Halstead halstead(Limpo limpo, Sintaxe sx, int de, int ate) {
        String t = limpo.texto;
        Map<String, Integer> operadores = new HashMap<>();
        Map<String, Integer> operandos = new HashMap<>();
        int i = de;
        int n = Math.min(ate, t.length());
        while (i < n) {
            char c = t.charAt(i);
            if (Character.isWhitespace(c)) {
                i++;
                continue;
            }
            Literal literal = limpo.strings.get(i);
            if (literal != null) {
                operandos.merge("\"" + literal.conteudo(), 1, Integer::sum);
                i = Math.max(i + 1, literal.fim());
                continue;
            }
            if (c == '"') {          // aspa que fecha uma string interpolada
                i++;
                continue;
            }
            if (Character.isLetter(c) || c == '_' || c == '$') {
                int j = i + 1;
                while (j < n && (Character.isLetterOrDigit(t.charAt(j)) || t.charAt(j) == '_' || t.charAt(j) == '$')) j++;
                String palavra = t.substring(i, j);
                (sx.palavras.contains(palavra) ? operadores : operandos).merge(palavra, 1, Integer::sum);
                i = j;
                continue;
            }
            if (Character.isDigit(c)) {
                int j = i + 1;
                while (j < n && (Character.isLetterOrDigit(t.charAt(j)) || t.charAt(j) == '.' || t.charAt(j) == '_')) j++;
                operandos.merge(t.substring(i, j), 1, Integer::sum);
                i = j;
                continue;
            }
            String simbolo = null;
            for (String s : SIMBOLOS) {
                if (t.startsWith(s, i)) {
                    simbolo = s;
                    break;
                }
            }
            if (simbolo == null) simbolo = String.valueOf(c);
            if (!")]}".contains(simbolo)) operadores.merge(simbolo, 1, Integer::sum);   // o par conta uma vez
            i += simbolo.length();
        }
        int n1 = operadores.size();
        int n2 = operandos.size();
        int total1 = operadores.values().stream().mapToInt(Integer::intValue).sum();
        int total2 = operandos.values().stream().mapToInt(Integer::intValue).sum();
        int vocabulario = n1 + n2;
        int tamanho = total1 + total2;
        double volume = vocabulario > 1 ? tamanho * (Math.log(vocabulario) / Math.log(2)) : 0;
        double dificuldade = n2 > 0 ? (n1 / 2.0) * ((double) total2 / n2) : 0;
        double esforco = dificuldade * volume;
        return new MetricasCodigo.Halstead(n1, n2, total1, total2, vocabulario, tamanho, arredondar(volume, 1),
                arredondar(dificuldade, 1), arredondar(esforco, 0), arredondar(volume / 3000, 2));
    }

    private static double arredondar(double valor, int casas) {
        double fator = Math.pow(10, casas);
        return Math.round(valor * fator) / fator;
    }
}
