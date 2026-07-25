# 🤖 Inteligência Artificial Aplicada à Geração Automática de Casos de Teste Unitários

Este projeto apresenta o desenvolvimento de uma **ferramenta web para geração automática de testes unitários em Java**, utilizando **Inteligência Artificial**, **análise estática de código** e **métricas de cobertura**.

A solução foi desenvolvida como **Trabalho de Conclusão de Curso (TCC)** do curso de **Sistemas de Informação da Universidade Federal de Santa Maria (UFSM)** e tem como objetivo reduzir o esforço manual na escrita de testes, aumentar a cobertura de código e fornecer **explicações claras e auditáveis** para cada teste gerado.

---

## 🎯 Objetivo

Criar uma ferramenta que:
- Gere **casos de teste unitários automaticamente**
- Priorize testes com base em **risco real do código**
- Utilize **IA explicável**, fornecendo justificativas textuais
- Integre-se a **pipelines CI/CD**
- Apresente **dashboards visuais de cobertura**

---

## 🧠 Como Funciona (Visão Geral)

O fluxo da ferramenta é composto por **7 etapas automatizadas**:

1. Submissão de código (`.java` ou `.zip`) via interface web  
2. Execução de uma pipeline automatizada com **GitHub Actions**  
3. Análise estática do código com **SonarCloud**  
4. Geração de testes unitários com **IA (Groq)** baseada nas métricas  
5. Medição da cobertura com **JaCoCo**  
6. Consolidação visual dos resultados no **Codecov**  
7. Apresentação dos testes, explicações e métricas na interface web  

---

## 🚀 Funcionalidades

- 📤 Upload de arquivos `.java` ou `.zip`
- 🔍 Análise estática orientada por métricas do SonarCloud
- 🧪 Geração automática de testes unitários em **JUnit**
- 🧠 Uso de IA com **priorização por risco**
- 📝 Explicações textuais para cada teste gerado
- 📊 Medição automática de cobertura de código
- 📈 Dashboards visuais com Codecov
- 🔁 Execução totalmente automatizada via CI/CD

---

## 🛠️ Tecnologias Utilizadas

### Backend / Infraestrutura
- **Java**
- **Spring Boot**
- **JUnit**
- **Gradle**
- **GitHub Actions**

### Qualidade e Cobertura
- **SonarCloud**
- **JaCoCo**
- **Codecov**

### Inteligência Artificial
- **Groq (LLM para geração de testes)**
- Geração orientada por métricas e explicabilidade

---

## 📁 Estrutura Geral do Projeto

```bash
📦 projeto
 ┣ 📂 backend
 ┃ ┣ 📂 src
 ┃ ┣ 📜 build.gradle
 ┃ ┗ 📜 application.yml
 ┣ 📂 pipeline
 ┃ ┗ 📜 github-actions.yml
 ┣ 📂 entrada-usuario
 ┃ ┣ 📂 codigo
 ┃ ┣ 📂 testes-gerados
 ┃ ┣ 📂 explicacoes
 ┃ ┗ 📜 relatorio-sonar.json
 ┣ 📜 README.md
