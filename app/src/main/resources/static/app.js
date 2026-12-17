'use strict';

/*
 * Interface do Code Analyzer (sem dependências externas).
 *
 * Rotas (no hash da URL, para que a página possa ser recarregada ou compartilhada):
 *   #/                 → formulário de envio
 *   #/analise/<id>     → progresso em tempo real e resultados
 *   #/analise/<id>/executar → aba "Executar testes" (todos ou apenas os selecionados)
 */

const $ = (seletor, raiz = document) => raiz.querySelector(seletor);

const estado = {
  info: null,
  aba: 'colar',
  arquivo: null,
  analiseId: null,
  analise: null,
  fonteEventos: null,
  atualizacaoAgendada: null,
  assinaturas: new Map(),   // índice do arquivo → assinatura do último render
  abertos: new Set(),       // arquivos expandidos
  abaArquivo: new Map(),    // índice do arquivo → aba ativa
  vista: 'resultados',      // 'resultados' | 'executar'
  selecao: new Map(),       // índice do arquivo → Set de ids de testes marcados
  filtroTestes: '',
  somenteFalhas: false,
  executando: false,
  assinaturaExecucao: null,
  verificacaoIa: null,
};

const ROTULOS_CASO = {
  PASSOU: ['✓', 'passou'],
  FALHOU: ['✗', 'falhou'],
  ERRO: ['!', 'erro'],
  IGNORADO: ['–', 'ignorado'],
};

const ROTULOS_SITUACAO = {
  APROVADO: ['Testes aprovados', 'selo-ok'],
  REPROVADO: ['Testes falhando', 'selo-erro'],
  ERRO_COMPILACAO: ['Teste não compila', 'selo-erro'],
  FONTE_NAO_COMPILA: ['Código não compila isolado', 'selo-aviso'],
  TEMPO_ESGOTADO: ['Tempo esgotado', 'selo-aviso'],
  NAO_EXECUTADO: ['Não executado', ''],
};

const ROTULOS_ETAPA = {
  PENDENTE: 'Na fila',
  ANALISANDO: 'Analisando',
  GERANDO: 'Gerando testes',
  EXECUTANDO: 'Executando',
  CORRIGINDO: 'Corrigindo (auto-healing)',
  EXPLICANDO: 'Explicando',
  CONCLUIDO: 'Concluído',
  ERRO: 'Erro',
  CANCELADO: 'Cancelado',
};

const ROTULOS_STATUS = {
  NA_FILA: 'Na fila',
  EM_ANDAMENTO: 'Em andamento',
  CONCLUIDA: 'Concluída',
  FALHOU: 'Falhou',
  CANCELADA: 'Cancelada',
};

const EXEMPLOS = {
  java: ['ContaBancaria.java', `public class ContaBancaria {

    private final String titular;
    private double saldo;

    public ContaBancaria(String titular, double saldoInicial) {
        if (titular == null || titular.isBlank()) {
            throw new IllegalArgumentException("Titular obrigatório");
        }
        if (saldoInicial < 0) {
            throw new IllegalArgumentException("Saldo inicial negativo");
        }
        this.titular = titular;
        this.saldo = saldoInicial;
    }

    public void depositar(double valor) {
        if (valor <= 0) {
            throw new IllegalArgumentException("Depósito deve ser positivo");
        }
        saldo += valor;
    }

    public void sacar(double valor) {
        if (valor <= 0) {
            throw new IllegalArgumentException("Saque deve ser positivo");
        }
        if (valor > saldo) {
            throw new IllegalStateException("Saldo insuficiente");
        }
        saldo -= valor;
    }

    public void transferir(ContaBancaria destino, double valor) {
        sacar(valor);
        destino.depositar(valor);
    }

    public double getSaldo() {
        return saldo;
    }

    public String getTitular() {
        return titular;
    }
}
`],
  python: ['carrinho.py', `class Carrinho:
    def __init__(self):
        self.itens = {}

    def adicionar(self, produto, preco, quantidade=1):
        if preco < 0:
            raise ValueError("preço negativo")
        if quantidade <= 0:
            raise ValueError("quantidade deve ser positiva")
        atual = self.itens.get(produto, (preco, 0))[1]
        self.itens[produto] = (preco, atual + quantidade)

    def remover(self, produto):
        if produto not in self.itens:
            raise KeyError(produto)
        del self.itens[produto]

    def total(self, cupom=None):
        soma = sum(preco * qtd for preco, qtd in self.itens.values())
        if cupom == "DEZ":
            soma *= 0.9
        return round(soma, 2)
`],
  javascript: ['senha.js', `function validarSenha(senha) {
  const erros = [];
  if (typeof senha !== 'string') {
    throw new TypeError('A senha deve ser texto');
  }
  if (senha.length < 8) erros.push('mínimo de 8 caracteres');
  if (!/[A-Z]/.test(senha)) erros.push('uma letra maiúscula');
  if (!/[0-9]/.test(senha)) erros.push('um número');
  return { valida: erros.length === 0, erros };
}

module.exports = { validarSenha };
`],
  go: ['estatistica.go', `package estatistica

import "errors"

// Media calcula a média aritmética.
func Media(valores []float64) (float64, error) {
	if len(valores) == 0 {
		return 0, errors.New("lista vazia")
	}
	soma := 0.0
	for _, v := range valores {
		soma += v
	}
	return soma / float64(len(valores)), nil
}

// Maior devolve o maior valor da lista.
func Maior(valores []float64) (float64, error) {
	if len(valores) == 0 {
		return 0, errors.New("lista vazia")
	}
	maior := valores[0]
	for _, v := range valores[1:] {
		if v > maior {
			maior = v
		}
	}
	return maior, nil
}
`],
};

// ------------------------------------------------------------------ utilitários

function esc(texto) {
  return String(texto ?? '').replace(/[&<>"']/g, c => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
}

function formatarBytes(n) {
  if (n >= 1_000_000) return (n / 1_000_000).toFixed(1).replace('.', ',') + ' MB';
  return Math.max(1, Math.round(n / 1000)) + ' KB';
}

function percentual(parte, total) {
  return total ? Math.round(parte * 1000 / total) / 10 : null;
}

function formatarPct(v) {
  return v === null || v === undefined ? '—' : String(v).replace('.', ',') + '%';
}

function hora(instante) {
  return new Date(instante).toLocaleTimeString('pt-BR');
}

async function lerErro(resposta) {
  try {
    const corpo = await resposta.json();
    return corpo.detail || corpo.message || `Erro HTTP ${resposta.status}`;
  } catch {
    return `Erro HTTP ${resposta.status}`;
  }
}

/** Markdown simples e seguro (o HTML é escapado antes de qualquer transformação). */
function markdown(texto) {
  if (!texto) return '';
  const linhas = esc(texto).replace(/\r\n/g, '\n').split('\n');
  const html = [];
  let lista = null;
  let paragrafo = [];
  let bloco = null;

  const inline = s => s
    .replace(/`([^`]+)`/g, '<code>$1</code>')
    .replace(/\*\*([^*]+)\*\*/g, '<strong>$1</strong>')
    .replace(/(^|[^*])\*([^*\s][^*]*)\*/g, '$1<em>$2</em>')
    .replace(/(^|\W)_([^_\s][^_]*)_(?=\W|$)/g, '$1<em>$2</em>');
  const fecharParagrafo = () => {
    if (paragrafo.length) html.push('<p>' + inline(paragrafo.join(' ')) + '</p>');
    paragrafo = [];
  };
  const fecharLista = () => {
    if (lista) html.push(`</${lista}>`);
    lista = null;
  };

  for (const linha of linhas) {
    if (bloco !== null) {
      if (/^\s*```/.test(linha)) {
        html.push('<pre><code>' + bloco.join('\n') + '</code></pre>');
        bloco = null;
      } else {
        bloco.push(linha);
      }
      continue;
    }
    if (/^\s*```/.test(linha)) { fecharParagrafo(); fecharLista(); bloco = []; continue; }
    const titulo = linha.match(/^(#{1,6})\s+(.*)$/);
    if (titulo) {
      fecharParagrafo(); fecharLista();
      const nivel = Math.min(4, titulo[1].length + 1);
      html.push(`<h${nivel}>${inline(titulo[2])}</h${nivel}>`);
      continue;
    }
    const item = linha.match(/^\s*([-*+]|\d+[.)])\s+(.*)$/);
    if (item) {
      fecharParagrafo();
      const tipo = /\d/.test(item[1]) ? 'ol' : 'ul';
      if (lista !== tipo) { fecharLista(); html.push(`<${tipo}>`); lista = tipo; }
      html.push('<li>' + inline(item[2]) + '</li>');
      continue;
    }
    if (/^\s*&gt;\s?/.test(linha)) {
      fecharParagrafo(); fecharLista();
      html.push('<blockquote>' + inline(linha.replace(/^\s*&gt;\s?/, '')) + '</blockquote>');
      continue;
    }
    if (/^\s*(---|\*\*\*)\s*$/.test(linha)) { fecharParagrafo(); fecharLista(); html.push('<hr>'); continue; }
    if (!linha.trim()) { fecharParagrafo(); fecharLista(); continue; }
    if (lista && /^\s{2,}/.test(linha)) { // continuação de item
      html[html.length - 1] = html[html.length - 1].replace(/<\/li>$/, ' ' + inline(linha.trim()) + '</li>');
      continue;
    }
    fecharLista();
    paragrafo.push(linha.trim());
  }
  if (bloco !== null) html.push('<pre><code>' + bloco.join('\n') + '</code></pre>');
  fecharParagrafo();
  fecharLista();
  return html.join('\n');
}

/** Código com números de linha e, opcionalmente, marcação de cobertura. */
function blocoCodigo(codigo, cobertura) {
  const classes = new Map();
  if (cobertura) {
    cobertura.linhasCobertas.forEach(l => classes.set(l, ['c', 'coberta']));
    cobertura.linhasParciais.forEach(l => classes.set(l, ['p', 'parcialmente coberta']));
    cobertura.linhasNaoCobertas.forEach(l => classes.set(l, ['u', 'não coberta']));
  }
  const linhas = String(codigo ?? '').replace(/\n$/, '').split('\n');
  const corpo = linhas.map((linha, i) => {
    const marca = classes.get(i + 1);
    const atributos = marca ? ` class="${marca[0]}" title="Linha ${i + 1}: ${marca[1]}"` : '';
    return `<tr${atributos}><td class="n">${i + 1}</td><td class="t">${esc(linha) || ' '}</td></tr>`;
  }).join('');
  return `<div class="codigo"><table><tbody>${corpo}</tbody></table></div>`;
}

function baixarTexto(nome, conteudo) {
  const url = URL.createObjectURL(new Blob([conteudo], { type: 'text/plain;charset=utf-8' }));
  const a = Object.assign(document.createElement('a'), { href: url, download: nome });
  document.body.append(a);
  a.click();
  a.remove();
  setTimeout(() => URL.revokeObjectURL(url), 1000);
}

async function copiar(texto, botao) {
  try {
    await navigator.clipboard.writeText(texto);
    const original = botao.textContent;
    botao.textContent = 'Copiado!';
    setTimeout(() => { botao.textContent = original; }, 1500);
  } catch {
    botao.textContent = 'Não foi possível copiar';
  }
}

// ------------------------------------------------------------------ informações do servidor

async function carregarInfo() {
  try {
    const resposta = await fetch('/api/info');
    if (!resposta.ok) throw new Error(await lerErro(resposta));
    estado.info = await resposta.json();
  } catch (e) {
    mostrarAlerta($('#aviso-ia'), 'Não foi possível conectar ao servidor: ' + e.message);
    return;
  }
  const info = estado.info;
  $('#versao').textContent = 'v' + info.versao;

  atualizarStatusIa(info.ia);

  const select = $('#linguagem');
  select.innerHTML = info.linguagens.map(l =>
    `<option value="${esc(l.id)}">${esc(l.nome)}${l.executavel ? ' — testes executados' : ''}</option>`).join('');
  select.value = 'java';

  $('#lista-linguagens').innerHTML = info.linguagens.map(l =>
    `<li class="${l.executavel ? 'executavel' : ''}" title="${esc(l.frameworkTeste)}${l.executor ? ' · ' + esc(l.executor) : ''}">`
    + `${esc(l.nome)} <small>.${l.extensoes.map(esc).join(' .')}</small></li>`).join('');

  $('#limite-arquivos').textContent = `Até ${info.limites.maxArquivos} arquivos são analisados por envio `
    + `(máx. ${formatarBytes(info.limites.maxBytesPorArquivo)} por arquivo, ${formatarBytes(info.limites.maxBytesUpload)} por upload).`;
  atualizarDicaExecucao();
}

/** Pílula e aviso do estado da IA. Se houver um problema (ex.: Ollama fechado), verifica de novo a cada 10 s. */
function atualizarStatusIa(ia) {
  const pilula = $('#status-ia');
  const ok = ia.configurada && !ia.problema;
  pilula.hidden = false;
  pilula.textContent = !ia.configurada ? 'IA não configurada' : 'IA: ' + ia.descricao + (ia.problema ? ' (indisponível)' : '');
  pilula.title = ia.problema || pilula.textContent;
  pilula.classList.toggle('desligada', !ok);
  if (!ia.configurada) {
    mostrarAlerta($('#aviso-ia'), 'A IA não está configurada neste servidor. Use o Ollama (local e gratuito) ou defina '
      + 'IA_API_KEY no arquivo .env e reinicie a aplicação. Veja o README.');
  } else {
    mostrarAlerta($('#aviso-ia'), ia.problema || '');
  }
  clearTimeout(estado.verificacaoIa);
  if (ia.configurada && ia.problema) {
    estado.verificacaoIa = setTimeout(async () => {
      try {
        const resposta = await fetch('/api/info');
        if (resposta.ok) atualizarStatusIa((await resposta.json()).ia);
      } catch { /* servidor fora do ar: tenta na próxima */ }
    }, 10000);
  }
}

function atualizarDicaExecucao() {
  const info = estado.info;
  if (!info) return;
  const dica = $('#dica-execucao');
  if (!info.execucaoHabilitada) {
    dica.textContent = 'A execução de testes está desabilitada neste servidor: os testes serão gerados e explicados, mas não executados.';
    return;
  }
  if (estado.aba === 'colar') {
    const l = info.linguagens.find(x => x.id === $('#linguagem').value);
    dica.textContent = l && l.executavel
      ? `Os testes serão executados com ${l.executor}, com até ${info.maxTentativas} tentativa(s) de correção automática.`
      : `Para ${l ? l.nome : 'esta linguagem'} os testes são gerados e explicados, mas não executados neste servidor.`;
  } else {
    dica.textContent = 'Cada arquivo é analisado separadamente; os demais arquivos do projeto são usados como contexto.';
  }
}

function mostrarAlerta(elemento, mensagem) {
  elemento.textContent = mensagem;
  elemento.hidden = !mensagem;
}

// ------------------------------------------------------------------ formulário

function configurarFormulario() {
  const abas = [['colar', $('#aba-colar'), $('#painel-colar')], ['arquivo', $('#aba-arquivo'), $('#painel-arquivo')]];
  const ativar = nome => {
    estado.aba = nome;
    for (const [id, aba, painel] of abas) {
      const ativa = id === nome;
      aba.setAttribute('aria-selected', String(ativa));
      aba.tabIndex = ativa ? 0 : -1;
      painel.hidden = !ativa;
    }
    mostrarAlerta($('#erro-envio'), '');
    atualizarDicaExecucao();
  };
  abas.forEach(([id, aba]) => {
    aba.addEventListener('click', () => ativar(id));
    aba.addEventListener('keydown', e => {
      if (e.key === 'ArrowRight' || e.key === 'ArrowLeft') {
        const proximo = abas[(abas.findIndex(a => a[0] === id) + 1) % abas.length];
        ativar(proximo[0]);
        proximo[1].focus();
      }
    });
  });

  $('#linguagem').addEventListener('change', atualizarDicaExecucao);

  $('#exemplo').addEventListener('click', () => {
    const id = $('#linguagem').value;
    const exemplo = EXEMPLOS[id] || EXEMPLOS.java;
    if (!EXEMPLOS[id]) $('#linguagem').value = 'java';
    $('#nome').value = exemplo[0];
    $('#codigo').value = exemplo[1];
    atualizarDicaExecucao();
  });

  // Tab insere espaços no editor (Esc + Tab continua saindo do campo)
  let escPressionado = false;
  $('#codigo').addEventListener('keydown', e => {
    if (e.key === 'Escape') { escPressionado = true; return; }
    if (e.key === 'Tab' && !e.shiftKey && !escPressionado) {
      e.preventDefault();
      const t = e.target;
      t.setRangeText('    ', t.selectionStart, t.selectionEnd, 'end');
    }
    escPressionado = false;
  });

  const zona = $('#zona-envio');
  const entrada = $('#arquivo');
  const escolher = arquivo => {
    estado.arquivo = arquivo || null;
    const rotulo = $('#arquivo-escolhido');
    rotulo.hidden = !arquivo;
    if (arquivo) rotulo.textContent = `${arquivo.name} (${formatarBytes(arquivo.size)})`;
    mostrarAlerta($('#erro-envio'), '');
  };
  entrada.addEventListener('change', () => escolher(entrada.files[0]));
  ['dragenter', 'dragover'].forEach(ev => zona.addEventListener(ev, e => { e.preventDefault(); zona.classList.add('arrastando'); }));
  ['dragleave', 'drop'].forEach(ev => zona.addEventListener(ev, e => { e.preventDefault(); zona.classList.remove('arrastando'); }));
  zona.addEventListener('drop', e => escolher(e.dataTransfer.files[0]));

  $('#formulario').addEventListener('submit', enviar);
}

async function enviar(evento) {
  evento.preventDefault();
  const erro = $('#erro-envio');
  const dados = new FormData();
  if (estado.aba === 'colar') {
    const codigo = $('#codigo').value;
    if (!codigo.trim()) { mostrarAlerta(erro, 'Cole algum código antes de enviar.'); return; }
    dados.append('codigo', codigo);
    dados.append('linguagem', $('#linguagem').value);
    if ($('#nome').value.trim()) dados.append('nome', $('#nome').value.trim());
  } else {
    if (!estado.arquivo) { mostrarAlerta(erro, 'Escolha um arquivo de código ou um projeto .zip.'); return; }
    if (estado.info && estado.arquivo.size > estado.info.limites.maxBytesUpload) {
      mostrarAlerta(erro, `O arquivo tem ${formatarBytes(estado.arquivo.size)}; o limite é ${formatarBytes(estado.info.limites.maxBytesUpload)}.`);
      return;
    }
    dados.append('arquivo', estado.arquivo);
  }

  const botao = $('#enviar');
  botao.disabled = true;
  botao.textContent = 'Enviando…';
  mostrarAlerta(erro, '');
  try {
    const resposta = await fetch('/api/analises', { method: 'POST', body: dados });
    if (!resposta.ok) throw new Error(await lerErro(resposta));
    const analise = await resposta.json();
    estado.analise = analise;
    location.hash = '#/analise/' + analise.id;
  } catch (e) {
    mostrarAlerta(erro, e.message === 'Failed to fetch' ? 'Não foi possível conectar ao servidor.' : e.message);
  } finally {
    botao.disabled = false;
    botao.textContent = 'Analisar e gerar testes';
  }
}

// ------------------------------------------------------------------ análise: dados e eventos

function fecharEventos() {
  if (estado.fonteEventos) estado.fonteEventos.close();
  estado.fonteEventos = null;
  clearTimeout(estado.atualizacaoAgendada);
}

async function abrirAnalise(id) {
  fecharEventos();
  if (estado.analiseId !== id) {
    estado.analiseId = id;
    estado.assinaturas.clear();
    estado.abertos.clear();
    estado.abaArquivo.clear();
    estado.selecao.clear();
    estado.assinaturaExecucao = null;
    $('#arquivos').innerHTML = '';
    $('#execucao-arquivos').innerHTML = '';
    $('#execucao-erro').hidden = true;
    $('#registro').innerHTML = '';
    if (!estado.analise || estado.analise.id !== id) estado.analise = null;
  }
  mostrarTela('analise');
  if (estado.analise) renderizarAnalise(estado.analise);
  const ok = await atualizar();
  if (ok && !estado.analise.status.match(/CONCLUIDA|FALHOU|CANCELADA/)) conectarEventos(id);
}

async function atualizar() {
  const id = estado.analiseId;
  try {
    const resposta = await fetch('/api/analises/' + encodeURIComponent(id));
    if (id !== estado.analiseId) return false;
    if (!resposta.ok) {
      fecharEventos();
      mostrarAlerta($('#erro-analise'), await lerErro(resposta));
      $('#painel-progresso').hidden = true;
      return false;
    }
    estado.analise = await resposta.json();
    renderizarAnalise(estado.analise);
    return true;
  } catch {
    return false;
  }
}

function agendarAtualizacao(atraso = 400) {
  clearTimeout(estado.atualizacaoAgendada);
  estado.atualizacaoAgendada = setTimeout(atualizar, atraso);
}

function conectarEventos(id) {
  const fonte = new EventSource('/api/analises/' + encodeURIComponent(id) + '/eventos');
  estado.fonteEventos = fonte;
  const tratar = ev => {
    const e = JSON.parse(ev.data);
    adicionarRegistro(e);
    atualizarProgresso(e.progresso, e.mensagem);
    if (ev.type === 'fim') {
      fecharEventos();
      atualizar();
    } else {
      agendarAtualizacao(ev.type === 'arquivo' ? 0 : 600);
    }
  };
  ['status', 'etapa', 'tentativa', 'arquivo', 'fim'].forEach(tipo => fonte.addEventListener(tipo, tratar));
  fonte.onerror = () => {
    // O navegador reconecta sozinho; se a análise não existe mais, para de tentar.
    if (fonte.readyState === EventSource.CLOSED) {
      estado.fonteEventos = null;
      atualizar().then(ok => {
        if (ok && !/CONCLUIDA|FALHOU|CANCELADA/.test(estado.analise.status) && estado.analiseId === id) {
          setTimeout(() => { if (estado.analiseId === id && !estado.fonteEventos) conectarEventos(id); }, 3000);
        }
      });
    }
  };
}

function adicionarRegistro(e) {
  const lista = $('#registro');
  if (lista.querySelector(`[data-id="${e.id}"]`)) return;
  const li = document.createElement('li');
  li.dataset.id = e.id;
  li.innerHTML = `<time>${esc(hora(e.instante))}</time><span>${esc(e.mensagem)}</span>`;
  lista.append(li);
  lista.scrollTop = lista.scrollHeight;
}

function atualizarProgresso(pct, mensagem) {
  $('#barra-progresso').style.width = pct + '%';
  $('.barra[role=progressbar]').setAttribute('aria-valuenow', pct);
  $('#progresso-pct').textContent = pct + '%';
  if (mensagem) $('#progresso-texto').textContent = mensagem;
}

async function cancelar() {
  const botao = $('#cancelar');
  botao.disabled = true;
  try {
    const resposta = await fetch(`/api/analises/${encodeURIComponent(estado.analiseId)}/cancelar`, { method: 'POST' });
    if (!resposta.ok && resposta.status !== 409) mostrarAlerta($('#erro-analise'), await lerErro(resposta));
  } finally {
    botao.disabled = false;
    agendarAtualizacao(0);
  }
}

// ------------------------------------------------------------------ análise: renderização

function renderizarAnalise(a) {
  const terminal = /CONCLUIDA|FALHOU|CANCELADA/.test(a.status);
  document.title = `${ROTULOS_STATUS[a.status]} · Code Analyzer`;
  $('#titulo-analise').textContent = terminal ? 'Resultado da análise' : 'Análise em andamento';
  $('#subtitulo-analise').textContent = `${a.origem} · ${a.modeloIa} · iniciada às ${hora(a.criadaEm)}`;
  $('#cancelar').hidden = terminal;
  const baixar = $('#baixar');
  baixar.hidden = !terminal || !a.arquivos.some(x => x.codigoTeste);
  baixar.href = `/api/analises/${encodeURIComponent(a.id)}/download`;

  $('#painel-progresso').hidden = terminal;
  if (!terminal) {
    const ativo = a.arquivos.find(x => !['PENDENTE', 'CONCLUIDO', 'ERRO', 'CANCELADO'].includes(x.etapa));
    atualizarProgresso(a.progresso, ativo ? `${ROTULOS_ETAPA[ativo.etapa]}: ${ativo.caminho}` : ROTULOS_STATUS[a.status] + '…');
  }

  mostrarAlerta($('#erro-analise'), a.status === 'FALHOU' ? 'A análise falhou: ' + (a.erro || 'erro desconhecido')
    : a.status === 'CANCELADA' ? 'A análise foi cancelada.' : '');

  renderizarResumo(a, terminal);

  const conteiner = $('#arquivos');
  a.arquivos.forEach(arq => {
    const assinatura = [arq.etapa, arq.tentativas.length, arq.execucao?.situacao, (arq.explicacao || '').length,
      (arq.analise || '').length, (arq.codigoTeste || '').length, arq.erro].join('|');
    let elemento = conteiner.querySelector(`[data-indice="${arq.indice}"]`);
    if (elemento && estado.assinaturas.get(arq.indice) === assinatura) return;
    estado.assinaturas.set(arq.indice, assinatura);
    const novo = criarPainelArquivo(arq, a.arquivos.length === 1);
    if (elemento) elemento.replaceWith(novo); else conteiner.append(novo);
  });

  const ignorados = $('#ignorados');
  ignorados.hidden = !a.ignorados.length;
  $('summary', ignorados).textContent = `${a.ignorados.length} arquivo(s) ignorado(s)`;
  $('ul', ignorados).innerHTML = a.ignorados.map(i => `<li>${esc(i)}</li>`).join('');

  if (estado.vista === 'executar') renderizarExecucao(a);
}

function renderizarResumo(a, terminal) {
  const resumo = $('#resumo');
  const executados = a.arquivos.filter(x => x.execucao && x.execucao.testesExecutados != null);
  if (!terminal || !a.arquivos.some(x => x.execucao)) { resumo.hidden = true; return; }
  const testes = executados.reduce((s, x) => s + x.execucao.testesExecutados, 0);
  const falhas = executados.reduce((s, x) => s + (x.execucao.testesFalharam || 0), 0);
  const coberturas = a.arquivos.map(x => x.execucao?.cobertura).filter(Boolean);
  const linhas = coberturas.reduce((s, c) => s + c.totalLinhas, 0);
  const cobertas = coberturas.reduce((s, c) => s + c.linhasExecutadas, 0);
  const aprovados = a.arquivos.filter(x => x.execucao?.situacao === 'APROVADO').length;
  const metricas = [
    [a.arquivos.length, 'arquivo(s) analisado(s)'],
    [executados.length ? `${testes - falhas}/${testes}` : '—', 'testes passando'],
    [coberturas.length ? formatarPct(percentual(cobertas, linhas)) : '—', 'cobertura de linhas'],
    [`${aprovados}/${a.arquivos.length}`, 'arquivo(s) com todos os testes aprovados'],
  ];
  resumo.innerHTML = metricas.map(([v, r]) =>
    `<div class="cartao metrica"><div class="metrica-valor">${esc(v)}</div><div class="metrica-rotulo">${esc(r)}</div></div>`).join('');
  resumo.hidden = false;
}

function seloArquivo(arq) {
  if (arq.etapa === 'ERRO') return '<span class="selo selo-erro">Erro</span>';
  if (arq.etapa === 'CANCELADO') return '<span class="selo">Cancelado</span>';
  if (arq.etapa !== 'CONCLUIDO') {
    const classe = arq.etapa === 'PENDENTE' ? '' : 'selo-ativo';
    return `<span class="selo ${classe}">${esc(ROTULOS_ETAPA[arq.etapa])}</span>`;
  }
  const [rotulo, classe] = ROTULOS_SITUACAO[arq.execucao?.situacao] || ['Concluído', ''];
  return `<span class="selo ${classe}">${esc(rotulo)}</span>`;
}

function criarPainelArquivo(arq, unico) {
  const elemento = $('#modelo-arquivo').content.firstElementChild.cloneNode(true);
  elemento.dataset.indice = arq.indice;
  const cabecalho = $('.arquivo-cabecalho', elemento);
  const corpo = $('.arquivo-corpo', elemento);
  $('.arquivo-nome', elemento).textContent = arq.caminho;

  const cobertura = arq.execucao?.cobertura;
  const pct = cobertura ? percentual(cobertura.linhasExecutadas, cobertura.totalLinhas) : null;
  $('.arquivo-meta', elemento).innerHTML =
    `<span class="selo">${esc(arq.linguagemNome)}</span>`
    + (arq.execucao?.testesExecutados != null
      ? `<span class="selo">${arq.execucao.testesExecutados - (arq.execucao.testesFalharam || 0)}/${arq.execucao.testesExecutados} testes</span>` : '')
    + (pct !== null ? `<span class="selo" title="Cobertura de linhas"><span class="mini-barra"><span style="width:${pct}%"></span></span> ${formatarPct(pct)}</span>` : '')
    + seloArquivo(arq);

  const podeAbrir = arq.etapa === 'CONCLUIDO' || arq.etapa === 'ERRO' || arq.analise || arq.codigoTeste;
  const aberto = estado.abertos.has(arq.indice) || (unico && podeAbrir && !estado.abertos.has(-1 - arq.indice));
  const definirAberto = valor => {
    cabecalho.setAttribute('aria-expanded', String(valor));
    corpo.hidden = !valor;
    if (valor) {
      estado.abertos.add(arq.indice);
      estado.abertos.delete(-1 - arq.indice);
      if (!corpo.childElementCount) preencherCorpo(corpo, arq);
    } else {
      estado.abertos.delete(arq.indice);
      estado.abertos.add(-1 - arq.indice); // lembra que o usuário fechou
    }
  };
  cabecalho.disabled = !podeAbrir;
  cabecalho.addEventListener('click', () => definirAberto(corpo.hidden));
  if (aberto && podeAbrir) definirAberto(true);
  return elemento;
}

function preencherCorpo(corpo, arq) {
  const abas = [];
  if (arq.erro) abas.push(['erro', 'Erro']);
  if (arq.codigoTeste) abas.push(['testes', 'Testes gerados']);
  if (arq.execucao?.cobertura) abas.push(['cobertura', 'Cobertura']);
  if (arq.metricas) abas.push(['metricas', 'Métricas']);
  if (arq.explicacao) abas.push(['explicacao', 'Explicação']);
  if (arq.analise) abas.push(['analise', 'Análise do código']);
  if (arq.execucao) abas.push(['execucao', 'Execução']);
  if (!abas.length) { corpo.innerHTML = '<div class="painel vazio">Ainda não há resultados para este arquivo.</div>'; return; }

  const prefixo = `arq${arq.indice}`;
  const ativa = abas.some(a => a[0] === estado.abaArquivo.get(arq.indice)) ? estado.abaArquivo.get(arq.indice) : abas[0][0];
  corpo.innerHTML = `<div class="abas" role="tablist">${abas.map(([id, rotulo]) =>
    `<button type="button" role="tab" class="aba" id="${prefixo}-aba-${id}" aria-controls="${prefixo}-${id}" data-aba="${id}"
       aria-selected="${id === ativa}" tabindex="${id === ativa ? 0 : -1}">${esc(rotulo)}</button>`).join('')}</div>`
    + abas.map(([id]) => `<div class="painel" role="tabpanel" id="${prefixo}-${id}" aria-labelledby="${prefixo}-aba-${id}" data-painel="${id}" ${id === ativa ? '' : 'hidden'}></div>`).join('');

  const montados = new Set();
  const montar = id => {
    if (montados.has(id)) return;
    montados.add(id);
    const painel = $(`[data-painel="${id}"]`, corpo);
    ({ erro: painelErro, testes: painelTestes, cobertura: painelCobertura, metricas: painelMetricas, explicacao: painelExplicacao,
      analise: painelAnalise, execucao: painelExecucao })[id](painel, arq);
  };
  montar(ativa);
  const botoes = [...corpo.querySelectorAll('[role=tab]')];
  const selecionar = botao => {
    botoes.forEach(b => {
      const sel = b === botao;
      b.setAttribute('aria-selected', String(sel));
      b.tabIndex = sel ? 0 : -1;
      $(`[data-painel="${b.dataset.aba}"]`, corpo).hidden = !sel;
    });
    estado.abaArquivo.set(arq.indice, botao.dataset.aba);
    montar(botao.dataset.aba);
  };
  botoes.forEach((b, i) => {
    b.addEventListener('click', () => selecionar(b));
    b.addEventListener('keydown', e => {
      const delta = e.key === 'ArrowRight' ? 1 : e.key === 'ArrowLeft' ? -1 : 0;
      if (!delta) return;
      const alvo = botoes[(i + delta + botoes.length) % botoes.length];
      selecionar(alvo);
      alvo.focus();
    });
  });
}

function painelErro(painel, arq) {
  painel.innerHTML = `<div class="alerta alerta-erro">${esc(arq.erro)}</div>`;
}

function painelTestes(painel, arq) {
  painel.innerHTML = `<div class="barra-ferramentas">
      <span><code>${esc(arq.nomeArquivoTeste || '')}</code>${arq.ferramenta ? ` <span class="discreto pequeno">· ${esc(arq.ferramenta)}</span>` : ''}</span>
      <span><button type="button" class="botao botao-secundario botao-mini" data-acao="copiar">Copiar</button>
      <button type="button" class="botao botao-secundario botao-mini" data-acao="baixar">Baixar arquivo</button></span>
    </div>${blocoCodigo(arq.codigoTeste)}`;
  $('[data-acao=copiar]', painel).addEventListener('click', e => copiar(arq.codigoTeste, e.currentTarget));
  $('[data-acao=baixar]', painel).addEventListener('click', () => baixarTexto(arq.nomeArquivoTeste || 'teste.txt', arq.codigoTeste));
}

function painelCobertura(painel, arq) {
  const c = arq.execucao.cobertura;
  const metrica = (rotulo, parte, total) => {
    const p = total ? percentual(parte, total) : null;
    return `<div><span class="discreto pequeno">${rotulo}</span><strong>${formatarPct(p)}</strong>
      <span class="discreto pequeno">${total ? `${parte} de ${total}` : 'não se aplica'}</span>
      <div class="barra fina"><div class="barra-preenchida" style="width:${p ?? 0}%"></div></div></div>`;
  };
  const metodos = c.metodos.length ? `<table class="tabela"><thead><tr><th>Método / função</th><th>Linha</th><th class="num">Linhas cobertas</th></tr></thead><tbody>
      ${c.metodos.map(m => `<tr><td><code>${esc(m.classe ? m.classe + '.' : '')}${esc(m.nome)}</code></td><td>${m.linha || '—'}</td>
        <td class="num">${m.linhasExecutadas}/${m.totalLinhas} ${m.linhasExecutadas === 0 ? '<span class="selo selo-erro">não testado</span>' : ''}</td></tr>`).join('')}
    </tbody></table>` : '';
  painel.innerHTML = `<div class="metricas-cobertura">
      ${metrica('Linhas', c.linhasExecutadas, c.totalLinhas)}
      ${metrica('Ramos (if/switch)', c.ramosExecutados, c.totalRamos)}
      ${metrica('Métodos', c.metodosExecutados, c.totalMetodos)}
    </div>
    <div class="barra-ferramentas"><strong>${esc(arq.caminho)}</strong>
      <span class="legenda"><span><i style="background:#22c55e"></i>coberta</span><span><i style="background:#eab308"></i>parcial</span><span><i style="background:#ef4444"></i>não coberta</span></span>
    </div>
    ${blocoCodigo(arq.codigoFonte, c)}${metodos}`;
}

// ------------------------------------------------------------------ aba Métricas

function numero(v, casas = 1) {
  return v === null || v === undefined ? '—' : Number(v).toLocaleString('pt-BR', { maximumFractionDigits: casas });
}

function faixaComplexidade(c) {
  if (c <= 10) return ['simples', ''];
  if (c <= 20) return ['moderada', 'selo-aviso'];
  if (c <= 50) return ['alta', 'selo-erro'];
  return ['muito alta', 'selo-erro'];
}

function faixaManutenibilidade(i) {
  if (i >= 20) return ['boa', 'selo-ok'];
  if (i >= 10) return ['moderada', 'selo-aviso'];
  return ['baixa', 'selo-erro'];
}

/** Cobertura de cada função, pelas linhas cobertas, parciais (meio ponto) e não cobertas do seu trecho. */
function coberturaPorFuncao(funcoes, c) {
  if (!c) return new Map();
  const tipo = new Map();
  c.linhasCobertas.forEach(l => tipo.set(l, 1));
  c.linhasParciais.forEach(l => tipo.set(l, 0.5));
  c.linhasNaoCobertas.forEach(l => tipo.set(l, 0));
  const resultado = new Map();
  for (const f of funcoes) {
    let soma = 0, total = 0;
    for (let l = f.linhaInicio; l <= f.linhaFim; l++) {
      if (tipo.has(l)) { soma += tipo.get(l); total++; }
    }
    if (total) resultado.set(f, soma / total);
  }
  return resultado;
}

/** CRAP (Change Risk Anti-Patterns): complexidade² × (1 − cobertura)³ + complexidade. Acima de 30 é risco. */
function crap(complexidade, cobertura) {
  return complexidade * complexidade * Math.pow(1 - cobertura, 3) + complexidade;
}

function dicaGrafico() {
  let d = document.getElementById('dica-grafico');
  if (!d) {
    d = document.createElement('div');
    d.id = 'dica-grafico';
    d.className = 'dica-grafico';
    d.setAttribute('role', 'tooltip');
    d.hidden = true;
    document.body.append(d);
    document.addEventListener('keydown', e => { if (e.key === 'Escape') d.hidden = true; });
    window.addEventListener('scroll', () => { d.hidden = true; }, { passive: true });
  }
  return d;
}

/** Liga uma dica (título + pares rótulo/valor) ao passar o mouse ou focar o elemento. */
function ligarDica(alvo, titulo, linhas) {
  const mostrar = (x, y) => {
    const d = dicaGrafico();
    const t = document.createElement('strong');
    t.textContent = titulo;
    d.replaceChildren(t, ...linhas.map(([rotulo, valor]) => {
      const linha = document.createElement('div');
      const r = document.createElement('span');
      r.textContent = rotulo;
      const v = document.createElement('b');
      v.textContent = valor;
      linha.append(r, v);
      return linha;
    }));
    d.hidden = false;
    const larg = d.offsetWidth, alt = d.offsetHeight;
    d.style.left = Math.max(8, Math.min(x + 14, innerWidth - larg - 8)) + 'px';
    d.style.top = (y + 16 + alt > innerHeight ? y - alt - 12 : y + 16) + 'px';
  };
  const esconder = () => { dicaGrafico().hidden = true; };
  alvo.addEventListener('pointermove', e => mostrar(e.clientX, e.clientY));
  alvo.addEventListener('pointerleave', esconder);
  alvo.addEventListener('focus', () => {
    const r = alvo.getBoundingClientRect();
    mostrar(r.left + r.width / 2, r.top + r.height / 2);
  });
  alvo.addEventListener('blur', esconder);
}

function escalaBonita(maximo) {
  const passo = maximo > 40 ? 10 : 5;
  return { max: Math.max(passo * 2, Math.ceil(maximo / passo) * passo), passo };
}

function painelMetricas(painel, arq) {
  const m = arq.metricas;
  const cobertura = arq.execucaoManual?.resultado?.cobertura || arq.execucao?.cobertura;
  const cobPorFuncao = coberturaPorFuncao(m.funcoes, cobertura);
  const pctComentario = m.linhasCodigo + m.linhasComentario
    ? Math.round(m.linhasComentario * 100 / (m.linhasCodigo + m.linhasComentario)) : 0;
  const maiorFuncao = m.funcoes.reduce((a, f) => (!a || f.complexidade > a.complexidade ? f : a), null);
  const [faixaMi, classeMi] = m.indiceManutenibilidade == null ? ['', ''] : faixaManutenibilidade(m.indiceManutenibilidade);

  const bloco = (valor, rotulo, extra = '', dica = '') =>
    `<div class="kpi" ${dica ? `title="${esc(dica)}"` : ''}><div class="kpi-valor">${valor}</div><div class="kpi-rotulo">${esc(rotulo)}</div>${extra ? `<div class="kpi-extra">${extra}</div>` : ''}</div>`;

  const kpis = [
    bloco(numero(m.linhasCodigo), 'linhas de código', `de ${numero(m.linhasTotais)} no arquivo`),
    bloco(numero(m.funcoes.length), 'funções e métodos'),
    bloco(numero(m.complexidadeMedia), 'complexidade média', 'por função',
      'Complexidade ciclomática: 1 + número de decisões (if, laços, case, catch, && e ||, ternário).'),
    bloco(numero(m.complexidadeMaxima), 'complexidade máxima',
      maiorFuncao ? `<code title="${esc(maiorFuncao.nome)}">${esc(maiorFuncao.nome)}</code>` : ''),
    m.indiceManutenibilidade == null ? '' : bloco(numero(m.indiceManutenibilidade), 'índice de manutenibilidade',
      `<span class="selo ${classeMi}">${faixaMi}</span> de 0 a 100`,
      'Fórmula do Visual Studio, a partir do volume de Halstead, da complexidade e das linhas: 20 ou mais é bom; de 10 a 19, moderado; abaixo de 10, baixo.'),
    bloco(`${pctComentario}%`, 'de comentários', `${numero(m.linhasComentario)} linha(s)`),
  ].join('');

  painel.innerHTML = `<div class="kpis">${kpis}</div>
    <section class="grafico" data-grafico="linhas"><h3>Composição das linhas</h3></section>
    <section class="grafico" data-grafico="complexidade"><h3>Complexidade ciclomática por função</h3></section>
    ${cobertura && cobPorFuncao.size ? '<section class="grafico" data-grafico="risco"><h3>Complexidade × cobertura dos testes</h3></section>' : ''}
    <section class="grafico" data-grafico="halstead"><h3>Halstead</h3></section>
    ${arq.metricasTestes ? '<section class="grafico" data-grafico="testes"><h3>Testes gerados</h3></section>' : ''}
    ${m.funcoes.length ? '<section class="grafico" data-grafico="tabela"></section>' : ''}
    <p class="discreto pequeno nota-metricas">Métricas calculadas por análise estática do texto, sem compilar o código: são aproximações para comparar funções e arquivos.</p>`;

  graficoLinhas($('[data-grafico=linhas]', painel), m);
  graficoComplexidade($('[data-grafico=complexidade]', painel), m, cobPorFuncao);
  if (cobertura && cobPorFuncao.size) graficoRisco($('[data-grafico=risco]', painel), m, cobPorFuncao);
  blocoHalstead($('[data-grafico=halstead]', painel), m.halstead);
  if (arq.metricasTestes) blocoTestes($('[data-grafico=testes]', painel), arq, m);
  if (m.funcoes.length) tabelaFuncoes($('[data-grafico=tabela]', painel), m, cobPorFuncao);
}

function graficoLinhas(secao, m) {
  const partes = [
    ['código', m.linhasCodigo, 1],
    ['comentários', m.linhasComentario, 2],
    ['em branco', m.linhasEmBranco, 3],
  ];
  const total = m.linhasTotais || 1;
  const barra = document.createElement('div');
  barra.className = 'segmentos';
  for (const [rotulo, valor, serie] of partes) {
    if (!valor) continue;
    const pct = valor * 100 / total;
    const seg = document.createElement('div');
    seg.className = `segmento serie-${serie}`;
    seg.style.flexGrow = valor;
    seg.tabIndex = 0;
    seg.setAttribute('aria-label', `${rotulo}: ${valor} linhas (${numero(pct, 0)}%)`);
    const texto = document.createElement('span');
    texto.textContent = `${numero(pct, 0)}%`;
    seg.append(texto);
    ligarDica(seg, rotulo[0].toUpperCase() + rotulo.slice(1), [['Linhas', numero(valor)], ['Do arquivo', `${numero(pct)}%`]]);
    barra.append(seg);
  }
  const legenda = document.createElement('div');
  legenda.className = 'legenda-grafico';
  legenda.innerHTML = partes.map(([rotulo, valor, serie]) =>
    `<span><i class="serie-${serie}"></i>${esc(rotulo)} <b>${numero(valor)}</b></span>`).join('');
  secao.append(barra, legenda);
}

function graficoComplexidade(secao, m, cobPorFuncao) {
  if (!m.funcoes.length) {
    secao.insertAdjacentHTML('beforeend', '<p class="discreto">Nenhuma função ou método foi encontrado neste arquivo.</p>');
    return;
  }
  const LIMITE = 10, MOSTRAR = 15;
  const ordenadas = [...m.funcoes].sort((a, b) => b.complexidade - a.complexidade || a.linhaInicio - b.linhaInicio);
  const visiveis = ordenadas.slice(0, MOSTRAR);
  const { max, passo } = escalaBonita(Math.max(LIMITE + 2, visiveis[0].complexidade * 1.12));
  const pos = v => `${v * 100 / max}%`;

  secao.insertAdjacentHTML('beforeend', `<p class="discreto pequeno">Quantos caminhos independentes cada função tem.
    Acima de ${LIMITE}, a função fica difícil de entender e de testar por completo.</p>`);
  const grafico = document.createElement('div');
  grafico.className = 'barras';
  const area = document.createElement('div');
  area.className = 'barras-area';
  let grade = '';
  for (let v = 0; v <= max; v += passo) grade += `<span class="grade" style="left:${pos(v)}"></span>`;
  area.innerHTML = `<div class="barras-fundo" aria-hidden="true">${grade}<span class="referencia" style="left:${pos(LIMITE)}"><span>limite recomendado: ${LIMITE}</span></span></div>`;
  for (const f of visiveis) {
    const linha = document.createElement('div');
    linha.className = 'barra-linha';
    linha.tabIndex = 0;
    linha.setAttribute('aria-label', `${f.nome}: complexidade ${f.complexidade}`);
    linha.innerHTML = `<span class="barra-nome"><code>${esc(f.nome)}</code></span>
      <span class="barra-trilho"><span class="barra-valor serie-1" style="width:${pos(f.complexidade)}"></span>
      <span class="barra-numero" style="left:${pos(f.complexidade)}">${f.complexidade}</span></span>`;
    const cob = cobPorFuncao.get(f);
    ligarDica(linha, f.nome, [
      ['Complexidade', `${f.complexidade} (${faixaComplexidade(f.complexidade)[0]})`],
      ['Linhas', `${f.linhaInicio}–${f.linhaFim}`],
      ['Parâmetros', String(f.parametros)],
      ['Aninhamento', String(f.aninhamento)],
      ...(cob === undefined ? [] : [['Cobertura', `${numero(cob * 100, 0)}%`]]),
    ]);
    area.append(linha);
  }
  const eixo = document.createElement('div');
  eixo.className = 'barras-eixo';
  let marcas = '';
  for (let v = 0; v <= max; v += passo) marcas += `<span style="left:${pos(v)}">${v}</span>`;
  eixo.innerHTML = `<div class="barras-marcas">${marcas}</div>`;
  eixo.setAttribute('aria-hidden', 'true');
  grafico.append(area, eixo);
  secao.append(grafico);
  if (ordenadas.length > MOSTRAR) {
    secao.insertAdjacentHTML('beforeend', `<p class="discreto pequeno">Mostrando as ${MOSTRAR} mais complexas de ${ordenadas.length} funções; todas estão na tabela abaixo.</p>`);
  }
}

function graficoRisco(secao, m, cobPorFuncao) {
  const LIMITE = 10;
  const L = 640, A = 300, me = 48, md = 20, mt = 16, mb = 42;
  const pontos = m.funcoes.filter(f => cobPorFuncao.has(f)).map(f => {
    const cob = cobPorFuncao.get(f);
    return { f, cob, crap: crap(f.complexidade, cob) };
  });
  const { max, passo } = escalaBonita(Math.max(LIMITE + 2, ...pontos.map(p => p.f.complexidade * 1.1)));
  const x = c => me + c * (L - me - md);
  const y = v => mt + (1 - v / max) * (A - mt - mb);

  // Funções no mesmo ponto viram um só marcador; a dica lista todas
  const grupos = new Map();
  for (const p of pontos) {
    const chave = `${Math.round(p.cob * 100)}|${p.f.complexidade}`;
    if (!grupos.has(chave)) grupos.set(chave, []);
    grupos.get(chave).push(p);
  }

  let svg = '';
  for (let v = 0; v <= max; v += passo) {
    svg += `<line class="grade" x1="${me}" x2="${L - md}" y1="${y(v)}" y2="${y(v)}"/><text class="eixo" x="${me - 8}" y="${y(v) + 4}" text-anchor="end">${v}</text>`;
  }
  for (let c = 0; c <= 100; c += 25) {
    svg += `<text class="eixo" x="${x(c / 100)}" y="${A - mb + 18}" text-anchor="middle">${c}%</text>`;
  }
  svg += `<line class="eixo-base" x1="${me}" x2="${L - md}" y1="${y(0)}" y2="${y(0)}"/>`;
  svg += `<line class="referencia" x1="${me}" x2="${L - md}" y1="${y(LIMITE)}" y2="${y(LIMITE)}"/>
    <text class="referencia-texto" x="${L - md}" y="${y(LIMITE) - 6}" text-anchor="end">limite recomendado: ${LIMITE}</text>`;
  svg += `<text class="eixo" x="${(me + L - md) / 2}" y="${A - 6}" text-anchor="middle">cobertura de linhas da função</text>
    <text class="eixo" transform="translate(13 ${(mt + A - mb) / 2}) rotate(-90)" text-anchor="middle">complexidade</text>`;

  const rotulados = new Set(pontos.filter(p => p.crap > 30).sort((a, b) => b.crap - a.crap).slice(0, 3));
  let marcadores = '';
  let rotulos = '';
  let i = 0;
  for (const grupo of grupos.values()) {
    const p = grupo[0];
    const cx = x(p.cob), cy = y(p.f.complexidade);
    marcadores += `<g class="ponto" tabindex="0" data-grupo="${i++}" aria-label="${esc(grupo.map(g => g.f.nome).join(', '))}: complexidade ${p.f.complexidade}, cobertura ${Math.round(p.cob * 100)}%">
      <circle class="alvo" cx="${cx}" cy="${cy}" r="12"/><circle class="marca serie-1" cx="${cx}" cy="${cy}" r="${grupo.length > 1 ? 6 : 5}"/></g>`;
    const rotulado = grupo.find(g => rotulados.has(g));
    if (rotulado) {
      const direita = cx < L - 160;
      rotulos += `<text class="rotulo-ponto" x="${cx + (direita ? 10 : -10)}" y="${cy + 4}" text-anchor="${direita ? 'start' : 'end'}">${esc(rotulado.f.nome)}${grupo.length > 1 ? ` +${grupo.length - 1}` : ''}</text>`;
    }
  }
  secao.insertAdjacentHTML('beforeend', `<p class="discreto pequeno">Cada ponto é uma função. As do alto à esquerda são complexas e pouco testadas:
      as de maior risco de mudança (CRAP acima de 30) aparecem com o nome.</p>
    <svg class="dispersao" viewBox="0 0 ${L} ${A}" role="img" aria-label="Dispersão da complexidade pela cobertura de cada função">${svg}${marcadores}${rotulos}</svg>`);
  const lista = [...grupos.values()];
  secao.querySelectorAll('.ponto').forEach(g => {
    const grupo = lista[Number(g.dataset.grupo)];
    const p = grupo[0];
    const nomes = grupo.map(q => q.f.nome);
    ligarDica(g, nomes.length > 1 ? `${nomes.length} funções` : nomes[0], [
      ...(nomes.length > 1 ? [['Funções', nomes.slice(0, 6).join(', ') + (nomes.length > 6 ? '…' : '')]] : []),
      ['Complexidade', String(p.f.complexidade)],
      ['Cobertura', `${numero(p.cob * 100, 0)}%`],
      ['CRAP', numero(Math.max(...grupo.map(q => q.crap)))],
    ]);
  });
}

function blocoHalstead(secao, h) {
  const itens = [
    [numero(h.vocabulario, 0), 'vocabulário', `${h.operadoresDistintos} operadores e ${h.operandosDistintos} operandos distintos`],
    [numero(h.tamanho, 0), 'tamanho', `${h.totalOperadores} operadores e ${h.totalOperandos} operandos no total`],
    [numero(h.volume, 0), 'volume', 'Quanta informação o código carrega, em bits: tamanho × log₂(vocabulário).'],
    [numero(h.dificuldade), 'dificuldade', 'Cresce com operadores distintos e operandos repetidos.'],
    [numero(h.esforco, 0), 'esforço', 'Dificuldade × volume: esforço mental estimado.'],
    [numero(h.bugsEstimados, 2), 'bugs estimados', 'Volume ÷ 3000: serve para comparar arquivos.'],
  ];
  secao.insertAdjacentHTML('beforeend', `<p class="discreto pequeno">Medidas a partir da contagem de operadores (palavras reservadas e símbolos) e operandos (nomes e valores).</p>
    <div class="kpis kpis-mini">${itens.map(([v, r, d]) =>
      `<div class="kpi" title="${esc(d)}"><div class="kpi-valor">${v}</div><div class="kpi-rotulo">${esc(r)}</div><div class="kpi-extra">${esc(d)}</div></div>`).join('')}</div>`);
}

function blocoTestes(secao, arq, m) {
  const t = arq.metricasTestes;
  const casos = arq.execucao?.testesExecutados;
  const proporcao = m.linhasCodigo ? t.linhasCodigo / m.linhasCodigo : null;
  const itens = [
    [numero(t.linhasCodigo), 'linhas de teste'],
    [numero(t.assercoes), 'asserções'],
    ...(casos != null ? [[numero(casos), 'casos executados'], [numero(casos ? t.assercoes / casos : 0), 'asserções por caso']] : []),
    [proporcao == null ? '—' : `${numero(proporcao)}×`, 'linhas de teste por linha de código'],
  ];
  secao.insertAdjacentHTML('beforeend', `<div class="kpis kpis-mini">${itens.map(([v, r]) =>
    `<div class="kpi"><div class="kpi-valor">${v}</div><div class="kpi-rotulo">${esc(r)}</div></div>`).join('')}</div>`);
}

function tabelaFuncoes(secao, m, cobPorFuncao) {
  const comCobertura = cobPorFuncao.size > 0;
  const ordenadas = [...m.funcoes].sort((a, b) => b.complexidade - a.complexidade || a.linhaInicio - b.linhaInicio);
  const linhas = ordenadas.map(f => {
    const [faixa, classe] = faixaComplexidade(f.complexidade);
    const cob = cobPorFuncao.get(f);
    const valorCrap = cob === undefined ? null : crap(f.complexidade, cob);
    const [faixaMi, classeMi] = f.indiceManutenibilidade == null ? ['', ''] : faixaManutenibilidade(f.indiceManutenibilidade);
    return `<tr><td><code>${esc(f.nome)}</code></td><td>${f.linhaInicio}–${f.linhaFim}</td>
      <td class="num">${f.linhas}</td><td class="num">${f.parametros}</td>
      <td class="num">${f.complexidade} <span class="selo ${classe}">${faixa}</span></td>
      <td class="num">${f.aninhamento}</td>
      <td class="num">${f.indiceManutenibilidade == null ? '—' : `${numero(f.indiceManutenibilidade)}${classeMi === 'selo-ok' ? '' : ` <span class="selo ${classeMi}">${faixaMi}</span>`}`}</td>
      ${comCobertura ? `<td class="num">${cob === undefined ? '—' : `${numero(cob * 100, 0)}%`}</td>
      <td class="num">${valorCrap === null ? '—' : numero(valorCrap)}${valorCrap > 30 ? ' <span class="selo selo-erro">risco</span>' : ''}</td>` : ''}</tr>`;
  }).join('');
  secao.innerHTML = `<details class="tabela-funcoes" ${m.funcoes.length <= 12 ? 'open' : ''}>
    <summary><h3>Tabela de funções (${m.funcoes.length})</h3></summary>
    <div class="tabela-rolagem"><table class="tabela"><thead><tr><th>Função</th><th>Linhas</th><th class="num">Linhas de código</th>
      <th class="num">Parâmetros</th><th class="num">Complexidade</th><th class="num">Aninhamento</th><th class="num">Manutenibilidade</th>
      ${comCobertura ? '<th class="num">Cobertura</th><th class="num" title="complexidade² × (1 − cobertura)³ + complexidade">CRAP</th>' : ''}</tr></thead>
    <tbody>${linhas}</tbody></table></div></details>`;
}

function painelExplicacao(painel, arq) {
  painel.innerHTML = `<div class="markdown">${markdown(arq.explicacao)}</div>`;
}

function painelAnalise(painel, arq) {
  painel.innerHTML = `<div class="markdown">${markdown(arq.analise)}</div>`;
}

function painelExecucao(painel, arq) {
  const e = arq.execucao;
  const [rotulo, classe] = ROTULOS_SITUACAO[e.situacao] || [e.situacao, ''];
  const tentativas = arq.tentativas.length ? `<h3>Tentativas</h3><ol class="tentativas">${arq.tentativas.map(t => {
      const [r, c] = ROTULOS_SITUACAO[t.situacao] || [t.situacao, ''];
      return `<li><strong>#${t.numero}</strong><span class="selo ${c}">${esc(r)}</span><span>${esc(t.resumo)}</span>
        <details><summary>Saída do terminal</summary><pre class="saida">${esc(t.saida)}</pre></details></li>`;
    }).join('')}</ol>
    <p class="discreto pequeno">Quando uma tentativa falha, a saída do terminal é enviada à IA para corrigir o teste. A melhor versão é mantida.</p>`
    : `<pre class="saida">${esc(e.saida)}</pre>`;
  const casos = e.casos?.length ? `<h3>Casos de teste</h3>${tabelaCasos(e.casos.map(c => ({ ...c, rodada: 'analise' })), null)}` : '';
  if (e.situacao === 'FONTE_NAO_COMPILA') {
    painel.innerHTML = blocoFonteNaoCompila(e.saida);
    return;
  }
  painel.innerHTML = `<p><span class="selo ${classe}">${esc(rotulo)}</span> ${esc(e.resumo)}</p>${casos}${tentativas}`;
}

// ------------------------------------------------------------------ aba "Executar testes"

function formatarDuracao(ms) {
  if (ms === null || ms === undefined) return '—';
  if (ms < 1) return '< 1 ms';
  if (ms < 1000) return Math.round(ms) + ' ms';
  return (ms / 1000).toFixed(2).replace('.', ',') + ' s';
}

const chaveCaso = c => `${c.id}\u0000${c.grupo}\u0000${c.nome}`;

/**
 * Linhas exibidas para um arquivo: a lista completa de testes (da análise ou da última execução
 * completa) com o resultado mais recente de cada um. Testes fora da última rodada ficam "pendentes".
 */
function casosDoArquivo(arq) {
  const base = arq.execucao?.casos || [];
  const manual = arq.execucaoManual;
  if (!manual) return base.map(c => ({ ...c, rodada: 'analise' }));
  const executados = manual.resultado?.casos || [];
  const porChave = new Map(executados.map(c => [chaveCaso(c), c]));
  const linhas = base.map(c => porChave.has(chaveCaso(c))
    ? { ...porChave.get(chaveCaso(c)), rodada: 'manual' } : { ...c, rodada: 'fora' });
  const conhecidas = new Set(base.map(chaveCaso));
  executados.forEach(c => { if (!conhecidas.has(chaveCaso(c))) linhas.push({ ...c, rodada: 'manual' }); });
  return linhas;
}

function arquivoExecutavel(arq) {
  return Boolean(arq.codigoTeste && arq.execucao
    && !['NAO_EXECUTADO', 'FONTE_NAO_COMPILA'].includes(arq.execucao.situacao));
}

/** Quando o próprio código enviado não compila, explica o motivo e mostra os erros do compilador. */
function blocoFonteNaoCompila(saida) {
  const erros = String(saida || '').replace(/^O código enviado não compila[^\n]*\n/, '').trim();
  return `<div class="alerta alerta-aviso"><strong>Os testes não foram executados porque o código enviado não compila sozinho.</strong>
      Isso costuma acontecer quando ele usa outras classes do projeto ou bibliotecas externas que não foram enviadas.
      Envie o projeto inteiro em .zip ou cole junto as classes de que ele depende. Os testes gerados continuam disponíveis
      na aba “Testes gerados”.</div>
    ${erros ? `<h3>Erros do compilador</h3><pre class="saida">${esc(erros)}</pre>` : ''}`;
}

/** Tabela de casos; com {@code indice} as linhas ganham caixas de seleção. */
function tabelaCasos(casos, indice) {
  const selecionavel = indice !== null && indice !== undefined;
  const marcados = selecionavel ? (estado.selecao.get(indice) || new Set()) : new Set();
  const linhas = casos.map(c => {
    const fora = c.rodada === 'fora';
    const [icone, classe] = fora ? ['•', 'pendente'] : (ROTULOS_CASO[c.status] || ['?', '']);
    const titulo = fora ? 'Não executado na última rodada' : classe;
    const grupo = c.grupo ? `<span class="grupo">${esc(c.grupo)} › </span>` : '';
    const mensagem = c.mensagem && !fora ? `<pre class="mensagem">${esc(c.mensagem)}</pre>` : '';
    const nome = selecionavel
      ? `<label for="caso-${indice}-${esc(c.idDom)}">${grupo}${esc(c.nome)}</label>` : `${grupo}${esc(c.nome)}`;
    const marca = selecionavel
      ? `<td class="marca"><input type="checkbox" id="caso-${indice}-${esc(c.idDom)}" data-indice="${indice}" data-id="${esc(c.id)}"
           ${marcados.has(c.id) ? 'checked' : ''} aria-label="Selecionar ${esc(c.nome)}"></td>` : '';
    return `<tr class="${classe}${marcados.has(c.id) ? ' selecionado' : ''}" data-busca="${esc((c.grupo + ' ' + c.nome + ' ' + c.id).toLowerCase())}"
        data-status="${fora ? 'PENDENTE' : esc(c.status)}">
      ${marca}<td class="icone" title="${esc(titulo)}">${icone}</td>
      <td>${nome}${mensagem}</td>
      <td class="num discreto">${fora ? '' : formatarDuracao(c.duracaoMs)}</td></tr>`;
  }).join('');
  return `<table class="tabela casos"><thead><tr>${selecionavel ? '<th></th>' : ''}<th></th><th>Teste</th><th class="num">Duração</th></tr></thead>
    <tbody>${linhas}</tbody></table>`;
}

function renderizarExecucao(a) {
  if (!a) return;
  const terminal = /CONCLUIDA|FALHOU|CANCELADA/.test(a.status);
  $('#execucao-aguarde').hidden = terminal;
  $('#execucao-conteudo').hidden = !terminal;
  if (!terminal) return;

  const assinatura = JSON.stringify([a.id, a.executandoTestes, a.arquivos.map(x => [x.execucaoManual?.executadaEm, x.execucao?.situacao])]);
  if (assinatura !== estado.assinaturaExecucao) {
    estado.assinaturaExecucao = assinatura;
    const conteiner = $('#execucao-arquivos');
    conteiner.innerHTML = '';
    a.arquivos.forEach(arq => conteiner.append(criarCartaoExecucao(arq)));
    renderizarResumoExecucao(a);
  }
  if (a.executandoTestes && !estado.executando) {
    $('#execucao-status').innerHTML = '<span class="girando">Há uma execução de testes em andamento…</span>';
    agendarAtualizacao(1500);
  } else if (!estado.executando) {
    const ultima = a.arquivos.map(x => x.execucaoManual?.executadaEm).filter(Boolean).sort().pop();
    $('#execucao-status').textContent = !a.arquivos.some(arquivoExecutavel)
      ? 'Nenhum arquivo pode ser executado; o motivo aparece em cada arquivo abaixo.'
      : ultima ? `Última execução às ${hora(ultima)}.` : 'Os resultados abaixo são da análise. Execute para atualizá-los.';
  }
  aplicarFiltro();
  atualizarSelecaoUi();
}

function renderizarResumoExecucao(a) {
  const linhas = a.arquivos.flatMap(casosDoArquivo).filter(c => c.rodada !== 'fora');
  const resumo = $('#execucao-resumo');
  if (!linhas.length) { resumo.hidden = true; return; }
  const conta = s => linhas.filter(c => c.status === s).length;
  const metricas = [
    [linhas.length, 'teste(s) com resultado'],
    [conta('PASSOU'), 'passaram'],
    [conta('FALHOU') + conta('ERRO'), 'falharam'],
    [conta('IGNORADO'), 'ignorado(s)'],
  ];
  resumo.innerHTML = metricas.map(([v, r], i) =>
    `<div class="cartao metrica"><div class="metrica-valor${i === 2 && v ? ' texto-erro' : ''}">${esc(v)}</div><div class="metrica-rotulo">${esc(r)}</div></div>`).join('');
  resumo.hidden = false;
}

function criarCartaoExecucao(arq) {
  const cartao = document.createElement('article');
  cartao.className = 'cartao exec-arquivo';
  cartao.dataset.indice = arq.indice;
  const executavel = arquivoExecutavel(arq);
  const casos = casosDoArquivo(arq);
  // ids no DOM: posição do caso, para não depender de caracteres especiais dos nomes
  casos.forEach((c, i) => { c.idDom = i; });
  const resultado = arq.execucaoManual?.resultado || arq.execucao;
  const [rotulo, classe] = resultado ? (ROTULOS_SITUACAO[resultado.situacao] || [resultado.situacao, '']) : ['Sem testes', ''];
  const cobertura = resultado?.cobertura;
  const pct = cobertura ? percentual(cobertura.linhasExecutadas, cobertura.totalLinhas) : null;

  cartao.innerHTML = `<div class="exec-cabecalho">
      ${executavel && casos.length ? `<input type="checkbox" class="marca-arquivo" data-indice="${arq.indice}" aria-label="Selecionar todos os testes de ${esc(arq.caminho)}">` : ''}
      <span class="arquivo-nome">${esc(arq.caminho)}</span>
      <span class="arquivo-meta">
        <span class="selo">${esc(arq.linguagemNome)}</span>
        ${resultado?.testesExecutados != null ? `<span class="selo">${resultado.testesExecutados - (resultado.testesFalharam || 0)}/${resultado.testesExecutados} passaram</span>` : ''}
        ${pct !== null ? `<span class="selo" title="Cobertura de linhas desta execução"><span class="mini-barra"><span style="width:${pct}%"></span></span> ${formatarPct(pct)}</span>` : ''}
        <span class="selo ${classe}">${esc(rotulo)}</span>
      </span>
      ${executavel ? `<button type="button" class="botao botao-secundario botao-mini" data-executar-arquivo="${arq.indice}">▶ Executar arquivo</button>` : ''}
    </div>
    <div class="exec-corpo"></div>`;

  const corpo = $('.exec-corpo', cartao);
  if (!executavel && arq.execucao?.situacao === 'FONTE_NAO_COMPILA') {
    corpo.innerHTML = blocoFonteNaoCompila(arq.execucao.saida);
    return cartao;
  }
  if (!executavel) {
    corpo.innerHTML = `<p class="vazio">${esc(arq.execucao?.resumo
      ? 'Não é possível executar: ' + arq.execucao.resumo + '.'
      : arq.erro ? 'Não há testes para executar: ' + arq.erro : 'Não há testes gerados para este arquivo.')}</p>`;
    return cartao;
  }
  if (casos.length) {
    corpo.innerHTML = tabelaCasos(casos, arq.indice);
  } else {
    corpo.innerHTML = `<p class="vazio">A lista de testes não está disponível (por exemplo, o arquivo de teste não compilou). Use “Executar arquivo” para rodá-lo inteiro.</p>`;
  }
  if (arq.execucaoManual) {
    const r = arq.execucaoManual.resultado;
    corpo.insertAdjacentHTML('afterbegin', `<p class="discreto pequeno">Executado às ${esc(hora(arq.execucaoManual.executadaEm))}
      ${arq.execucaoManual.selecao.length ? `· ${arq.execucaoManual.selecao.length} teste(s) selecionado(s)` : '· todos os testes'} — ${esc(r.resumo)}</p>`);
  }
  if (resultado?.saida) {
    corpo.insertAdjacentHTML('beforeend', `<details><summary>Saída do terminal</summary><pre class="saida">${esc(resultado.saida)}</pre></details>`);
  }
  if (cobertura) {
    const detalhes = document.createElement('details');
    detalhes.innerHTML = `<summary>Cobertura desta execução (${formatarPct(pct)} das linhas)</summary>`;
    detalhes.addEventListener('toggle', () => {
      if (detalhes.open && detalhes.childElementCount === 1) detalhes.insertAdjacentHTML('beforeend', blocoCodigo(arq.codigoFonte, cobertura));
    }, { once: false });
    corpo.append(detalhes);
  }
  return cartao;
}

function idsDoArquivo(indice, somenteVisiveis = false) {
  const linhas = [...document.querySelectorAll(`#execucao-arquivos [data-indice="${indice}"] tbody tr`)];
  return [...new Set(linhas.filter(tr => !somenteVisiveis || !tr.hidden).map(tr => $('input', tr)?.dataset.id).filter(Boolean))];
}

function totalSelecionados() {
  let total = 0;
  estado.selecao.forEach(ids => { total += ids.size; });
  return total;
}

function atualizarSelecaoUi() {
  document.querySelectorAll('#execucao-arquivos .casos input[type=checkbox]').forEach(caixa => {
    const marcado = estado.selecao.get(Number(caixa.dataset.indice))?.has(caixa.dataset.id) || false;
    caixa.checked = marcado;
    caixa.closest('tr').classList.toggle('selecionado', marcado);
  });
  document.querySelectorAll('#execucao-arquivos .marca-arquivo').forEach(caixa => {
    const indice = Number(caixa.dataset.indice);
    const todos = idsDoArquivo(indice);
    const marcados = estado.selecao.get(indice) || new Set();
    const quantos = todos.filter(id => marcados.has(id)).length;
    caixa.checked = quantos > 0 && quantos === todos.length;
    caixa.indeterminate = quantos > 0 && quantos < todos.length;
  });
  const total = totalSelecionados();
  const botao = $('#executar-selecionados');
  botao.textContent = total ? `Executar selecionados (${total})` : 'Executar selecionados';
  botao.disabled = !total || estado.executando || Boolean(estado.analise?.executandoTestes);
  $('#executar-todos').disabled = estado.executando || Boolean(estado.analise?.executandoTestes)
    || !estado.analise?.arquivos.some(arquivoExecutavel);
  document.querySelectorAll('[data-executar-arquivo]').forEach(b => { b.disabled = estado.executando; });
}

function alternarSelecao(indice, ids, marcar) {
  const conjunto = estado.selecao.get(indice) || new Set();
  ids.forEach(id => (marcar ? conjunto.add(id) : conjunto.delete(id)));
  if (conjunto.size) estado.selecao.set(indice, conjunto); else estado.selecao.delete(indice);
  atualizarSelecaoUi();
}

function aplicarFiltro() {
  const termo = estado.filtroTestes.trim().toLowerCase();
  const filtrando = Boolean(termo) || estado.somenteFalhas;
  document.querySelectorAll('#execucao-arquivos .exec-arquivo').forEach(cartao => {
    const linhas = [...cartao.querySelectorAll('.casos tbody tr')];
    let visiveis = 0;
    linhas.forEach(tr => {
      const ok = (!termo || tr.dataset.busca.includes(termo))
        && (!estado.somenteFalhas || ['FALHOU', 'ERRO'].includes(tr.dataset.status));
      tr.hidden = !ok;
      if (ok) visiveis++;
    });
    cartao.hidden = filtrando && visiveis === 0;
  });
}

async function executarTestes(pedidos, descricao) {
  if (estado.executando) return;
  estado.executando = true;
  mostrarAlerta($('#execucao-erro'), '');
  $('#execucao-status').innerHTML = `<span class="girando">${esc(descricao)}…</span>`;
  atualizarSelecaoUi();
  const id = estado.analiseId;
  try {
    const opcoes = { method: 'POST' };
    if (pedidos) {
      opcoes.headers = { 'Content-Type': 'application/json' };
      opcoes.body = JSON.stringify({ arquivos: pedidos });
    }
    const resposta = await fetch(`/api/analises/${encodeURIComponent(id)}/execucoes`, opcoes);
    if (id !== estado.analiseId) return;
    if (!resposta.ok) {
      mostrarAlerta($('#execucao-erro'), await lerErro(resposta));
      $('#execucao-status').textContent = '';
      return;
    }
    estado.analise = await resposta.json();
  } catch {
    mostrarAlerta($('#execucao-erro'), 'Não foi possível falar com o servidor. Verifique se ele ainda está em execução.');
    $('#execucao-status').textContent = '';
  } finally {
    estado.executando = false;
    if (id === estado.analiseId && estado.analise) renderizarAnalise(estado.analise);
    atualizarSelecaoUi();
  }
}

function mostrarVista(nome, atualizarUrl = true) {
  estado.vista = nome;
  document.querySelectorAll('.abas-vista [role=tab]').forEach(b => {
    const sel = b.dataset.vista === nome;
    b.setAttribute('aria-selected', String(sel));
    b.tabIndex = sel ? 0 : -1;
  });
  $('#vista-resultados').hidden = nome !== 'resultados';
  $('#vista-executar').hidden = nome !== 'executar';
  if (atualizarUrl && estado.analiseId) {
    history.replaceState(null, '', `#/analise/${estado.analiseId}${nome === 'executar' ? '/executar' : ''}`);
  }
  if (nome === 'executar') renderizarExecucao(estado.analise);
}

function configurarExecucao() {
  const abas = [...document.querySelectorAll('.abas-vista [role=tab]')];
  abas.forEach((b, i) => {
    b.addEventListener('click', () => mostrarVista(b.dataset.vista));
    b.addEventListener('keydown', e => {
      const delta = e.key === 'ArrowRight' ? 1 : e.key === 'ArrowLeft' ? -1 : 0;
      if (!delta) return;
      const alvo = abas[(i + delta + abas.length) % abas.length];
      mostrarVista(alvo.dataset.vista);
      alvo.focus();
    });
  });
  $('#executar-todos').addEventListener('click', () => executarTestes(null, 'Executando todos os testes'));
  $('#executar-selecionados').addEventListener('click', () => {
    const pedidos = [...estado.selecao.entries()].filter(([, ids]) => ids.size)
      .map(([indice, ids]) => ({ indice, testes: [...ids] }));
    if (pedidos.length) executarTestes(pedidos, `Executando ${totalSelecionados()} teste(s) selecionado(s)`);
  });
  const lista = $('#execucao-arquivos');
  lista.addEventListener('change', e => {
    const caixa = e.target;
    if (!(caixa instanceof HTMLInputElement) || caixa.type !== 'checkbox') return;
    const indice = Number(caixa.dataset.indice);
    if (caixa.classList.contains('marca-arquivo')) {
      alternarSelecao(indice, idsDoArquivo(indice, true), caixa.checked);
    } else {
      alternarSelecao(indice, [caixa.dataset.id], caixa.checked);
    }
  });
  lista.addEventListener('click', e => {
    const botao = e.target.closest('[data-executar-arquivo]');
    if (!botao) return;
    const arq = estado.analise.arquivos[Number(botao.dataset.executarArquivo)];
    executarTestes([{ indice: arq.indice, testes: [] }], `Executando os testes de ${arq.caminho}`);
  });
  $('#filtro-testes').addEventListener('input', e => { estado.filtroTestes = e.target.value; aplicarFiltro(); });
  $('#somente-falhas').addEventListener('change', e => { estado.somenteFalhas = e.target.checked; aplicarFiltro(); });
  $('#marcar-todos').addEventListener('click', () => {
    document.querySelectorAll('#execucao-arquivos .exec-arquivo').forEach(cartao => {
      const indice = Number(cartao.dataset.indice);
      alternarSelecao(indice, idsDoArquivo(indice, true), true);
    });
  });
  $('#desmarcar-todos').addEventListener('click', () => { estado.selecao.clear(); atualizarSelecaoUi(); });
}

// ------------------------------------------------------------------ navegação

function mostrarTela(nome) {
  $('#tela-envio').hidden = nome !== 'envio';
  $('#tela-analise').hidden = nome !== 'analise';
  window.scrollTo(0, 0);
}

function rota() {
  const m = location.hash.match(/^#\/analise\/([\w-]+)(\/executar)?$/);
  if (m) {
    abrirAnalise(m[1]);
    mostrarVista(m[2] ? 'executar' : 'resultados', false);
  } else {
    fecharEventos();
    estado.analiseId = null;
    document.title = 'Code Analyzer — testes unitários gerados por IA';
    mostrarTela('envio');
  }
}

configurarFormulario();
configurarExecucao();
$('#cancelar').addEventListener('click', cancelar);
window.addEventListener('hashchange', rota);
carregarInfo();
rota();
