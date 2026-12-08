package br.ufsm.codeanalyzer.execucao;

/** Situação de uma execução dos testes gerados. */
public enum Situacao {
    /** Todos os testes passaram. */
    APROVADO,
    /** Os testes compilaram, mas algum falhou. */
    REPROVADO,
    /** O arquivo de teste não compila / não pôde ser carregado. */
    ERRO_COMPILACAO,
    /** O próprio código do usuário não compila isoladamente (ex.: dependências externas). */
    FONTE_NAO_COMPILA,
    /** A execução excedeu o tempo limite. */
    TEMPO_ESGOTADO,
    /** Não foi possível executar (linguagem sem executor, ferramenta ausente ou execução desabilitada). */
    NAO_EXECUTADO;

    /** Indica se faz sentido pedir à IA uma correção do teste. */
    public boolean corrigivel() {
        return this == REPROVADO || this == ERRO_COMPILACAO || this == TEMPO_ESGOTADO;
    }
}
