// Reporter do node:test usado pelo Code Analyzer: grava um JSON por teste finalizado
// (inclusive suítes), com o caminho completo de nomes, para a lista de casos de teste.
export default async function* relatorio(fonte) {
  const pilha = [];
  for await (const evento of fonte) {
    const d = evento.data ?? {};
    if (evento.type === 'test:start') {
      pilha.length = d.nesting;
      pilha.push({ nome: d.name, filhos: false });
      if (d.nesting > 0 && pilha[d.nesting - 1]) pilha[d.nesting - 1].filhos = true;
    } else if (evento.type === 'test:pass' || evento.type === 'test:fail') {
      const detalhes = d.details ?? {};
      const atual = pilha[d.nesting];
      const erro = detalhes.error ? (detalhes.error.cause ?? detalhes.error) : null;
      yield JSON.stringify({
        caminho: pilha.slice(0, d.nesting).map((p) => p.nome).concat(d.name),
        tipo: detalhes.type === 'suite' ? 'suite' : 'test',
        folha: !(atual && atual.nome === d.name && atual.filhos),
        falhou: evento.type === 'test:fail',
        pulado: d.skip !== undefined || d.todo !== undefined,
        motivo: typeof d.skip === 'string' ? d.skip : typeof d.todo === 'string' ? d.todo : null,
        duracaoMs: detalhes.duration_ms ?? null,
        mensagem: erro ? String(erro.message ?? erro) : null,
      }) + '\n';
    }
  }
}
