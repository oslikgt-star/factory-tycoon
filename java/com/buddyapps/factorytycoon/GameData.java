package com.buddyapps.factorytycoon;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Factory Tycoon - dados e economia das Etapas 1 a 5 (revisao do Revisor 4).
 * Java puro, sem dependencias Android. Todas as formulas sao funcoes puras,
 * para o Executor ligar a UI/producao sem retrabalho.
 *
 * Convencoes de integracao:
 *  - ids sao String estaveis (ex.: "serraria", "tabuas"); nunca usar o nome exibido como chave.
 *  - Maquina.entrada2Id == null quando a receita tem um unico insumo.
 *  - nivel de maquina comeca em 1; MAX_NIVEL_MAQUINA = 5. Use podeMelhorar(nivel)
 *    antes de mostrar o botao de melhoria (custoMelhoria retorna -1 no nivel maximo).
 *  - contratarFuncionario numero n comeca em 1; demitir e GRATIS (custoDemissao() == 0).
 *  - pesquisas sao compra imediata (sem timer): pagar custo e desbloquear na hora.
 *  - Bonus de venda NAO se aplica a item comprado e revendido (ver TETO_BONUS_VENDA).
 */
public final class GameData {

    private GameData() { }

    // ------------------------------------------------------------------
    // Constantes de referencia
    // ------------------------------------------------------------------

    public static final int DINHEIRO_INICIAL = 1000;

    public static final int MUNDO_LARGURA = 12;
    public static final int MUNDO_ALTURA = 12;
    /** Area inicial liberada: bloco 4x4 (16 parcelas) com canto em (4,4), ou seja celulas 4..7 nos dois eixos. */
    public static final int PARCELA_INICIAL_LADO = 4;
    public static final int PARCELA_INICIAL_X = 4;
    public static final int PARCELA_INICIAL_Y = 4;

    public static final int MAX_NIVEL_MAQUINA = 5;
    /** Teto do multiplicador de eficiencia vindo de funcionarios (ver multiplicadorEficienciaFuncionarios). */
    public static final double EFICIENCIA_MAX_FUNCIONARIOS = 2.5;
    /** Bonus de eficiencia por funcionario alocado na maquina (+15% cada, antes do bonus de p_gestao). */
    public static final double BONUS_EFICIENCIA_POR_FUNCIONARIO = 0.15;
    public static final int MAX_FUNCIONARIOS = 30;

    /** Bonus de eficiencia por nivel de melhoria de maquina: eff = base * (1 + 0.12*(nivel-1)). */
    public static final double BONUS_EFICIENCIA_POR_NIVEL = 0.12;
    /** Salario base do 1o funcionario, em $/segundo. */
    public static final double SALARIO_BASE_POR_SEGUNDO = 0.30;
    /** Acrescimo de salario por posicao na equipe ($/s a mais para cada funcionario apos o 1o). */
    public static final double SALARIO_INCREMENTO_POR_FUNCIONARIO = 0.02;
    /** Teto de salario por funcionario ($/s), atingido na posicao 24. */
    public static final double SALARIO_TETO_POR_SEGUNDO = 0.75;

    /**
     * Teto do bonus total de preco de venda vindos de pesquisas: 5%.
     * O menor spread precoCompra/precoVenda entre todos os recursos e o de alimentos
     * (75/70 = 7,1% sobre a venda), entao mesmo com o bonus no teto comprar no mercado
     * e revender continua dando prejuizo (70 * 1,05 = 73,5 < 75). Alem disso, o bonus
     * de venda documentado NAO se aplica a item comprado e revendido: ele existe para
     * valorizar o produto SAINDO das suas maquinas (ver valorSaidaPorCiclo com Set).
     */
    public static final double TETO_BONUS_VENDA = 0.05;

    // Esteiras (Etapa 8): ocupam celula como maquina; cada esteira adjacente
    // (ortogonal) da bonus de velocidade a maquina vizinha. A pesquisa que
    // libera a construcao e a Automacao Basica ja existente (id real abaixo).
    public static final int ESTEIRA_CUSTO = 80;
    public static final String ESTEIRA_PESQUISA = "p_automacao_1";
    public static final int MAX_ESTEIRAS_ADJACENTES = 2;
    public static final double BONUS_ESTEIRA_POR_ADJACENTE = 0.10;

    // ------------------------------------------------------------------
    // Recursos (cadeias Etapa 1-5: bruto -> intermediario -> produto final)
    // Regra de preco: precoCompra > precoVenda no MESMO item (sem arbitragem),
    // mas o produto processado vende por mais que o custo dos insumos comprados.
    // ------------------------------------------------------------------

    public static final class Recurso {
        public final String id;
        public final String nome;
        public final int etapa;
        public final int precoCompra;
        public final int precoVenda;

        public Recurso(String id, String nome, int etapa, int precoCompra, int precoVenda) {
            this.id = id;
            this.nome = nome;
            this.etapa = etapa;
            this.precoCompra = precoCompra;
            this.precoVenda = precoVenda;
        }
    }

    public static final List<Recurso> RECURSOS = Collections.unmodifiableList(Arrays.asList(
            // Etapa 1 - Madeira
            new Recurso("madeira_bruta",       "Madeira Bruta",        1,   5,   3),
            new Recurso("tabuas",              "Tabuas",               1,  13,  12),
            new Recurso("caixas_madeira",      "Caixas de Madeira",    1,  55,  50),
            new Recurso("ferramentas",         "Ferramentas",          2,  95,  85),
            // Etapa 2 - Metal
            new Recurso("minerio_ferro",       "Minerio de Ferro",     2,   8,   5),
            new Recurso("lingotes",            "Lingotes",             2,  28,  22),
            new Recurso("pecas_metalicas",     "Pecas Metalicas",      2,  95,  85),
            // Etapa 3 - Alimentos
            new Recurso("graos",               "Graos",                3,   4,   2),
            new Recurso("farinha",             "Farinha",              3,  14,  11),
            new Recurso("alimentos",           "Alimentos Processados",3,  75,  70),
            // Etapa 4 - Eletronicos
            new Recurso("componentes_brutos",  "Componentes Brutos",   4,  20,  13),
            new Recurso("circuitos",           "Circuitos",            4,  65,  54),
            new Recurso("dispositivos",        "Dispositivos",         4, 210, 190),
            // Etapa 5 - Avancado
            new Recurso("materiais_compostos", "Materiais Compostos",  5,  45,  30),
            new Recurso("ligas_avancadas",     "Ligas Avancadas",      5, 140, 115),
            new Recurso("robos",               "Robos",                5, 550, 500)
    ));

    /**
     * Produtos finais vendidos automaticamente apos sair da maquina (Etapa 3+):
     * sao as saidas finais de cadeia, nao intermediarios. pecas_metalicas e produto
     * final vendavel da Oficina Mecanica (a Ferramentaria consome tabuas+lingotes,
     * nao pecas). Todo id desta lista e a saida de alguma maquina e tem precoVenda > 0.
     */
    public static final Set<String> PRODUTOS_FINAIS = Collections.unmodifiableSet(
            new HashSet<String>(Arrays.asList(
                    "caixas_madeira", "ferramentas", "pecas_metalicas", "alimentos", "dispositivos", "robos")));

    /** true se o recurso e produto final (venda automatica); false para null/desconhecido. */
    public static boolean ehProdutoFinal(String recursoId) {
        return recursoId != null && PRODUTOS_FINAIS.contains(recursoId);
    }

    // ------------------------------------------------------------------
    // Maquinas
    // tempoCicloSegundos: segundos por ciclo (com eficiencia 1.0 e nivel 1).
    // eficienciaBase varia por maquina (0,90 a 1,15): nao e tudo 1.0.
    // capacidade: unidades em estoque interno por insumo/produto.
    // pesquisaNecessaria: null = disponivel desde o inicio.
    // Custos canonicos travados pelo Executor: serraria 150, fundicao 500,
    // oficina_mecanica 900, montadora 3000, lab_tec 7000.
    // ------------------------------------------------------------------

    public static final class Maquina {
        public final String id;
        public final String nome;
        public final int etapa;
        public final String entradaId;
        public final int entradaQtd;
        /** Segundo insumo opcional; null quando nao ha. */
        public final String entrada2Id;
        public final int entrada2Qtd;
        public final String saidaId;
        public final int saidaQtd;
        public final int custoBase;
        public final double tempoCicloSegundos;
        public final int capacidade;
        public final double eficienciaBase;
        public final String pesquisaNecessaria;

        public Maquina(String id, String nome, int etapa,
                       String entradaId, int entradaQtd,
                       String entrada2Id, int entrada2Qtd,
                       String saidaId, int saidaQtd,
                       int custoBase, double tempoCicloSegundos,
                       int capacidade, double eficienciaBase,
                       String pesquisaNecessaria) {
            this.id = id;
            this.nome = nome;
            this.etapa = etapa;
            this.entradaId = entradaId;
            this.entradaQtd = entradaQtd;
            this.entrada2Id = entrada2Id;
            this.entrada2Qtd = entrada2Qtd;
            this.saidaId = saidaId;
            this.saidaQtd = saidaQtd;
            this.custoBase = custoBase;
            this.tempoCicloSegundos = tempoCicloSegundos;
            this.capacidade = capacidade;
            this.eficienciaBase = eficienciaBase;
            this.pesquisaNecessaria = pesquisaNecessaria;
        }

        /**
         * Reembolso padrao ao demolir: 50% do custoBase.
         * ATENCAO (migracao): prefira 50% do custoPago persistido por maquina;
         * este metodo usa o custoBase ATUAL e so serve de fallback.
         */
        public int reembolsoDemolicao() {
            return custoBase / 2;
        }
    }

    public static final List<Maquina> MAQUINAS = Collections.unmodifiableList(Arrays.asList(
            // Etapa 1 - Madeira
            new Maquina("serraria", "Serraria", 1,
                    "madeira_bruta", 2, null, 0,
                    "tabuas", 2,
                    150, 4.0, 20, 1.10, null),
            new Maquina("marcenaria", "Marcenaria", 1,
                    "tabuas", 3, null, 0,
                    "caixas_madeira", 1,
                    550, 10.0, 15, 0.90, "p_marcenaria"),
            // Etapa 2 - Metal
            new Maquina("fundicao", "Fundicao", 2,
                    "minerio_ferro", 3, null, 0,
                    "lingotes", 2,
                    500, 6.0, 25, 0.95, "p_metalurgia"),
            new Maquina("oficina_mecanica", "Oficina Mecanica", 2,
                    "lingotes", 2, null, 0,
                    "pecas_metalicas", 1,
                    900, 11.0, 20, 1.05, "p_oficina_avancada"),
            new Maquina("ferramentaria", "Ferramentaria", 2,
                            "tabuas", 2, "lingotes", 1,
                            "ferramentas", 1,
                            1200, 9.0, 15, 0.90, "p_ferramentaria"),
            // Etapa 3 - Alimentos
            new Maquina("moinho", "Moinho", 3,
                    "graos", 3, null, 0,
                    "farinha", 2,
                    800, 4.0, 30, 1.15, "p_agricultura"),
            new Maquina("fabrica_alimentos", "Fabrica de Alimentos", 3,
                    "farinha", 3, null, 0,
                    "alimentos", 1,
                    1500, 6.0, 20, 1.00, "p_industria_alimenticia"),
            // Etapa 4 - Eletronicos
            new Maquina("fabrica_circuitos", "Fabrica de Circuitos", 4,
                    "componentes_brutos", 2, null, 0,
                    "circuitos", 2,
                    1800, 9.0, 25, 0.90, "p_eletronica_basica"),
            new Maquina("montadora", "Montadora Eletronica", 4,
                    "circuitos", 2, null, 0,
                    "dispositivos", 1,
                    3000, 10.0, 20, 1.10, "p_montadora_digital"),
            // Etapa 5 - Avancado
            new Maquina("refinaria_avancada", "Refinaria Avancada", 5,
                    "materiais_compostos", 2, null, 0,
                    "ligas_avancadas", 2,
                    4000, 12.0, 25, 0.95, "p_materiais_avancados"),
            new Maquina("lab_tec", "Laboratorio Tec.", 5,
                    "ligas_avancadas", 2, "circuitos", 1,
                    "robos", 1,
                    7000, 14.0, 15, 1.00, "p_robotica")
    ));

    // ------------------------------------------------------------------
    // Bonus de pesquisas (agregacao definida)
    //  - bonusEficienciaTotal(Set): soma ADITIVA dos bonusEficiencia das pesquisas
    //    compradas, aplicada como fator unico (1 + soma). Nada de compor
    //    multiplicativamente (1.10 * 1.05 * ...). Maximo possivel hoje: +45%.
    //  - bonusVendaTotal(Set): soma aditiva dos bonusPrecoVenda, com TETO de 5%
    //    (TETO_BONUS_VENDA). Ver a nota de arbitragem na constante.
    //  - bonusEficienciaPorFuncionarioTotal(Set): soma aditiva dos bonus por
    //    funcionario (hoje so p_gestao, +0,05); entra no multiplicador de
    //    funcionarios, nao no bonusEficienciaTotal.
    // Conjuntos null ou vazios valem 0 em todas.
    // ------------------------------------------------------------------

    public static double bonusEficienciaTotal(Set<String> pesquisasCompradas) {
        double total = 0;
        if (pesquisasCompradas == null) return total;
        for (Pesquisa p : PESQUISAS) {
            if (pesquisasCompradas.contains(p.id)) total += p.bonusEficiencia;
        }
        return total;
    }

    public static double bonusVendaTotal(Set<String> pesquisasCompradas) {
        double total = 0;
        if (pesquisasCompradas == null) return 0;
        for (Pesquisa p : PESQUISAS) {
            if (pesquisasCompradas.contains(p.id)) total += p.bonusPrecoVenda;
        }
        return Math.min(TETO_BONUS_VENDA, total);
    }

    public static double bonusEficienciaPorFuncionarioTotal(Set<String> pesquisasCompradas) {
        double total = 0;
        if (pesquisasCompradas == null) return total;
        for (Pesquisa p : PESQUISAS) {
            if (pesquisasCompradas.contains(p.id)) total += p.bonusEficienciaPorFuncionario;
        }
        return total;
    }

    // ------------------------------------------------------------------
    // Melhorias de maquina (progressivo, niveis 1..5)
    // custoMelhoria(custoBase, nivelAtual) = custoBase * 0.25 * 1.30^(nivelAtual-1)
    //   ou seja, o expoente e (nivelAtual - 1): para subir do nivel 1: 0.25x base;
    //   nivel 2: 0.325x; nivel 3: 0.4225x; nivel 4 (para o 5): 0.549x a base.
    // No nivel MAX_NIVEL_MAQUINA nao ha melhoria: custoMelhoria retorna -1 e
    // podeMelhorar(nivel) retorna false (a UI deve esconder/desabilitar o botao).
    // ------------------------------------------------------------------

    public static boolean podeMelhorar(int nivelAtual) {
        return nivelAtual >= 1 && nivelAtual < MAX_NIVEL_MAQUINA;
    }

    public static int custoMelhoria(int custoBase, int nivelAtual) {
        if (nivelAtual < 1) nivelAtual = 1;
        if (!podeMelhorar(nivelAtual)) return -1; // nivel maximo
        double fator = 0.25 * Math.pow(1.30, nivelAtual - 1);
        return (int) Math.round(custoBase * fator);
    }

    public static int custoMelhoria(String maquinaId, int nivelAtual) {
        Maquina m = maquinaPorId(maquinaId);
        return m == null ? -1 : custoMelhoria(m.custoBase, nivelAtual);
    }

    /**
     * Eficiencia efetiva de uma maquina:
     *   eficienciaBase * (1 + 0.12*(nivel-1)) * (1 + bonusEficienciaTotal(pesquisas))
     *   * multiplicadorEficienciaFuncionarios(funcionariosNaMaquina, pesquisas)
     */
    public static double eficienciaMaquina(String maquinaId, int nivel, int funcionariosNaMaquina,
                                           Set<String> pesquisasCompradas) {
        Maquina m = maquinaPorId(maquinaId);
        if (m == null) return 0.0;
        if (nivel < 1) nivel = 1;
        double porNivel = 1.0 + BONUS_EFICIENCIA_POR_NIVEL * (nivel - 1);
        double porPesquisas = 1.0 + bonusEficienciaTotal(pesquisasCompradas);
        return m.eficienciaBase * porNivel * porPesquisas
                * multiplicadorEficienciaFuncionarios(funcionariosNaMaquina, pesquisasCompradas);
    }

    /** Overload legado: delega com o conjunto vazio de pesquisas. */
    public static double eficienciaMaquina(String maquinaId, int nivel, int funcionariosNaMaquina) {
        return eficienciaMaquina(maquinaId, nivel, funcionariosNaMaquina, null);
    }

    /** Tempo de ciclo efetivo (s): tempo base dividido pela eficiencia efetiva. */
    public static double tempoCicloEfetivo(String maquinaId, int nivel, int funcionariosNaMaquina,
                                           Set<String> pesquisasCompradas) {
        Maquina m = maquinaPorId(maquinaId);
        double eff = eficienciaMaquina(maquinaId, nivel, funcionariosNaMaquina, pesquisasCompradas);
        return (m == null || eff <= 0) ? -1 : m.tempoCicloSegundos / eff;
    }

    /** Overload legado: delega com o conjunto vazio de pesquisas. */
    public static double tempoCicloEfetivo(String maquinaId, int nivel, int funcionariosNaMaquina) {
        return tempoCicloEfetivo(maquinaId, nivel, funcionariosNaMaquina, null);
    }

    // ------------------------------------------------------------------
    // Funcionarios (progressivo)
    // custoContratacao(n) = round(70 * n^1.35): n=1 -> 70, n=5 -> 615, n=10 -> 1567
    // salario do funcionario de posicao n: 0,30 + 0,02*(n-1) $/s, teto 0,75 $/s.
    // eficiencia: +15% por funcionario alocado (+0,05 extra cada um com p_gestao),
    // teto 2,5x (atingido com 10 funcionarios sem p_gestao; mais cedo com ela).
    // DEMISSAO E GRATIS (custoDemissao() == 0): salario nunca vira dreno permanente;
    // o custo de contratar de novo apenas segue a curva de custoContratacao.
    // ------------------------------------------------------------------

    public static int custoContratacao(int numeroFuncionario) {
        if (numeroFuncionario < 1) numeroFuncionario = 1;
        return (int) Math.round(70 * Math.pow(numeroFuncionario, 1.35));
    }

    /** Custo de demitir um funcionario: zero, de proposito (ver nota acima). */
    public static int custoDemissao() {
        return 0;
    }

    /** Salario ($/s) do funcionario de posicao n (1 = primeiro contratado). */
    public static double salarioPorSegundo(int posicaoFuncionario) {
        if (posicaoFuncionario < 1) posicaoFuncionario = 1;
        return Math.min(SALARIO_TETO_POR_SEGUNDO,
                SALARIO_BASE_POR_SEGUNDO + SALARIO_INCREMENTO_POR_FUNCIONARIO * (posicaoFuncionario - 1));
    }

    /** Salario total ($/s) de todos os funcionarios atuais. */
    public static double salarioTotalPorSegundo(int totalFuncionarios) {
        double total = 0;
        for (int i = 1; i <= totalFuncionarios; i++) total += salarioPorSegundo(i);
        return total;
    }

    /**
     * Multiplicador de eficiencia por funcionario alocado numa maquina:
     * (0,15 + bonusPorFuncionario das pesquisas) por funcionario, teto 2,5x.
     */
    public static double multiplicadorEficienciaFuncionarios(int funcionariosNaMaquina,
                                                             Set<String> pesquisasCompradas) {
        if (funcionariosNaMaquina <= 0) return 1.0;
        double porFuncionario = BONUS_EFICIENCIA_POR_FUNCIONARIO
                + bonusEficienciaPorFuncionarioTotal(pesquisasCompradas);
        double mult = 1.0 + porFuncionario * funcionariosNaMaquina;
        return Math.min(EFICIENCIA_MAX_FUNCIONARIOS, mult);
    }

    /** Overload legado: delega com o conjunto vazio de pesquisas (sem p_gestao). */
    public static double multiplicadorEficienciaFuncionarios(int funcionariosNaMaquina) {
        return multiplicadorEficienciaFuncionarios(funcionariosNaMaquina, null);
    }

    // ------------------------------------------------------------------
    // Parcelas / terrenos - UMA formula so: custoParcela(anel, ordemNoAnel)
    // Anel = distancia Chebyshev ate o bloco inicial 4x4 em (4,4)..(7,7)
    // (1 = vizinha do bloco). No mundo 12x12 so existem aneis 1..4
    // (celula (0,0) e (11,11) estao a distancia 4 do bloco).
    // Custo base por anel (primeira parcela do anel); dentro do anel, cada
    // parcela ja comprada naquele anel adiciona +6% ao preco da proxima.
    // ------------------------------------------------------------------

    /** Custo base ($) da primeira parcela de cada anel (indice = anel; indice 0 nao usado). */
    private static final int[] CUSTO_BASE_POR_ANEL = {0, 250, 450, 750, 1150};

    public static int custoParcelaPorAnel(int anel) {
        if (anel < 1) return 0; // dentro da area inicial: ja liberada
        if (anel < CUSTO_BASE_POR_ANEL.length) return CUSTO_BASE_POR_ANEL[anel];
        // Defensivo: anel 5+ nao existe no mundo 12x12 a partir do bloco 4..7.
        return CUSTO_BASE_POR_ANEL[CUSTO_BASE_POR_ANEL.length - 1];
    }

    /**
     * Unica formula de preco de parcela:
     * base do anel multiplicada por (1 + 0.06*ordemNoAnel),
     * onde ordemNoAnel = quantas parcelas ja foram compradas naquele anel (0 = primeira).
     */
    public static int custoParcela(int anel, int ordemNoAnel) {
        if (anel < 1) return 0;
        if (ordemNoAnel < 0) ordemNoAnel = 0;
        return (int) Math.round(custoParcelaPorAnel(anel) * (1.0 + 0.06 * ordemNoAnel));
    }

    /**
     * Anel de uma celula (x,y) em relacao ao bloco inicial padrao (4,4)..(7,7).
     * Retorna 0 se a celula esta dentro do bloco inicial.
     */
    public static int anelDaParcela(int x, int y) {
        return anelDaParcela(x, y, PARCELA_INICIAL_X, PARCELA_INICIAL_Y);
    }

    /**
     * Anel de uma celula (x,y) em relacao ao bloco inicial [iniX..iniX+3] x [iniY..iniY+3].
     * Retorna 0 se a celula esta dentro do bloco inicial. Ex.: bloco em (0,0): celula (4,0) -> anel 1.
     */
    public static int anelDaParcela(int x, int y, int iniX, int iniY) {
        int fimX = iniX + PARCELA_INICIAL_LADO - 1;
        int fimY = iniY + PARCELA_INICIAL_LADO - 1;
        int dx = x < iniX ? iniX - x : (x > fimX ? x - fimX : 0);
        int dy = y < iniY ? iniY - y : (y > fimY ? y - fimY : 0);
        return Math.max(dx, dy);
    }

    // ------------------------------------------------------------------
    // Pesquisas (compra imediata, sem timer)
    // bonusEficiencia: valor ADITIVO somado aos demais (ver bonusEficienciaTotal).
    // bonusPrecoVenda: valor ADITIVO, mas o total e limitado a TETO_BONUS_VENDA (5%).
    // bonusEficienciaPorFuncionario: somado aos +15% de cada funcionario (so p_gestao).
    //
    // Pre-requisitos por etapa, sem pular etapa: a PRIMEIRA pesquisa de cada etapa
    // exige a pesquisa-chave da etapa anterior, onde "chave" e a primeira pesquisa
    // de desbloqueio daquela etapa:
    //   E1 chave p_marcenaria -> E2 p_metalurgia -> E3 p_agricultura
    //   -> E4 p_eletronica_basica -> E5 p_materiais_avancados.
    // Assim nenhuma cadeia trava atras do FECHAMENTO de uma cadeia pior
    // (p_eletronica_basica NAO exige mais p_industria_alimenticia).
    // ------------------------------------------------------------------

    public static final class Pesquisa {
        public final String id;
        public final String nome;
        public final int etapa;
        public final String categoria;
        public final int custo;
        public final String[] preRequisitos;
        public final String[] desbloqueiaMaquinas;
        /** Bonus aditivo de eficiencia global (0 = sem bonus). Ex.: 0.10 = +10%. */
        public final double bonusEficiencia;
        /** Bonus aditivo de preco de venda. O TOTAL e limitado a 5% (TETO_BONUS_VENDA). */
        public final double bonusPrecoVenda;
        /** Bonus aditivo por funcionario alocado (0 = sem bonus). Ex.: 0.05 = +5% por funcionario. */
        public final double bonusEficienciaPorFuncionario;
        public final String descricao;

        public Pesquisa(String id, String nome, int etapa, String categoria, int custo,
                        String[] preRequisitos, String[] desbloqueiaMaquinas,
                        double bonusEficiencia, double bonusPrecoVenda,
                        double bonusEficienciaPorFuncionario, String descricao) {
            this.id = id;
            this.nome = nome;
            this.etapa = etapa;
            this.categoria = categoria;
            this.custo = custo;
            this.preRequisitos = preRequisitos == null ? new String[0] : preRequisitos;
            this.desbloqueiaMaquinas = desbloqueiaMaquinas == null ? new String[0] : desbloqueiaMaquinas;
            this.bonusEficiencia = bonusEficiencia;
            this.bonusPrecoVenda = bonusPrecoVenda;
            this.bonusEficienciaPorFuncionario = bonusEficienciaPorFuncionario;
            this.descricao = descricao;
        }
    }

    public static final List<Pesquisa> PESQUISAS = Collections.unmodifiableList(Arrays.asList(
            // Etapa 1 - Madeira / gestao inicial (chave da etapa: p_marcenaria)
            new Pesquisa("p_marcenaria", "Marcenaria", 1, "Madeira", 350,
                    null, new String[]{"marcenaria"}, 0, 0, 0,
                    "Desbloqueia a Marcenaria (Tabuas -> Caixas)."),
            new Pesquisa("p_automacao_1", "Automacao Basica", 1, "Automacao", 400,
                    null, null, 0.10, 0, 0,
                    "+10% de eficiencia em todas as maquinas."),
            new Pesquisa("p_logistica", "Logistica", 1, "Gestao", 500,
                    null, null, 0, 0.05, 0,
                    "+5% no preco de venda dos produtos das suas maquinas (teto global de 5%)."),
            // Etapa 2 - Metal (1a pesquisa exige a chave da E1)
            new Pesquisa("p_metalurgia", "Metalurgia", 2, "Metal", 600,
                    new String[]{"p_marcenaria"}, new String[]{"fundicao"}, 0, 0, 0,
                    "Desbloqueia a Fundicao (Minerio -> Lingotes)."),
            new Pesquisa("p_ferramentaria", "Ferramentaria", 2, "Metal", 800,
                    new String[]{"p_metalurgia"}, new String[]{"ferramentaria"}, 0, 0, 0,
                    "Desbloqueia a Ferramentaria (Tabuas + Lingote -> Ferramentas)."),
            new Pesquisa("p_oficina_avancada", "Oficina Avancada", 2, "Metal", 900,
                    new String[]{"p_metalurgia"}, new String[]{"oficina_mecanica"}, 0.05, 0, 0,
                    "Desbloqueia a Oficina Mecanica e +5% de eficiencia."),
            new Pesquisa("p_gestao", "Gestao de Pessoal", 2, "Gestao", 1000,
                    null, null, 0, 0, 0.05,
                    "Cada funcionario alocado rende +20% de eficiencia em vez de +15% (+0,05)."),
            // Etapa 3 - Alimentos (1a pesquisa exige a chave da E2)
            new Pesquisa("p_agricultura", "Agricultura", 3, "Alimentos", 700,
                    new String[]{"p_metalurgia"}, new String[]{"moinho"}, 0, 0, 0,
                    "Desbloqueia o Moinho (Graos -> Farinha)."),
            new Pesquisa("p_industria_alimenticia", "Industria Alimenticia", 3, "Alimentos", 1100,
                    new String[]{"p_agricultura"}, new String[]{"fabrica_alimentos"}, 0, 0.03, 0,
                    "Desbloqueia a Fabrica de Alimentos e +3% de preco de venda (teto global de 5%)."),
            new Pesquisa("p_automacao_2", "Automacao Industrial", 3, "Automacao", 1200,
                    new String[]{"p_automacao_1", "p_oficina_avancada"}, null, 0.15, 0, 0,
                    "+15% de eficiencia em todas as maquinas (soma com Automacao Basica)."),
            // Etapa 4 - Eletronicos (1a pesquisa exige a chave da E3, NAO o fechamento dela)
            new Pesquisa("p_eletronica_basica", "Eletronica Basica", 4, "Eletronicos", 1800,
                    new String[]{"p_agricultura"}, new String[]{"fabrica_circuitos"}, 0, 0, 0,
                    "Desbloqueia a Fabrica de Circuitos."),
            new Pesquisa("p_montadora_digital", "Montadora Digital", 4, "Eletronicos", 2600,
                    new String[]{"p_eletronica_basica"}, new String[]{"montadora"}, 0.05, 0.03, 0,
                    "Desbloqueia a Montadora Eletronica, +5% eficiencia e +3% venda (teto de 5%)."),
            new Pesquisa("p_exportacao", "Exportacao Premium", 4, "Gestao", 3000,
                    new String[]{"p_logistica", "p_montadora_digital"}, null, 0, 0.08, 0,
                    "+8% de preco de venda antes do teto global de 5% (o teto manda)."),
            // Etapa 5 - Avancado (1a pesquisa exige a chave da E4)
            new Pesquisa("p_materiais_avancados", "Materiais Avancados", 5, "Avancado", 4000,
                    new String[]{"p_eletronica_basica"}, new String[]{"refinaria_avancada"}, 0, 0, 0,
                    "Desbloqueia a Refinaria Avancada (Compostos -> Ligas)."),
            new Pesquisa("p_robotica", "Robotica", 5, "Avancado", 6500,
                    new String[]{"p_materiais_avancados"}, new String[]{"lab_tec"}, 0.10, 0.05, 0,
                    "Desbloqueia o Laboratorio Tec. (Ligas + Circuito -> Robos) e +10% de eficiencia.")
    ));

    // ------------------------------------------------------------------
    // Missoes / conquistas iniciais
    // Semantica de cada condicaoTipo (a logica da Etapa 3 deve seguir isto):
    //  - "produzir": conta SOMENTE unidades que SAIRAM de maquinas (saida de ciclo).
    //    Compras no mercado NUNCA contam para esta missao.
    //  - "lucro": lucro LIQUIDO acumulado = vendas - compras - salarios pagos
    //    (nao e receita bruta de vendas).
    //  - "contratar": funcionarios ATUAIS (contratados menos demitidos) neste momento;
    //    demitir reduz o contador de uma missao ainda nao concluida.
    //  - "expandir": parcelas compradas alem do bloco inicial (comprar e permanente).
    //  - "pesquisar": total de pesquisas ja compradas (comprar e permanente).
    // ------------------------------------------------------------------

    public static final class Missao {
        public final String id;
        public final String nome;
        public final String descricao;
        /** Tipo de condicao para a logica da Etapa 3 checar progresso. */
        public final String condicaoTipo;
        /** Recurso alvo quando condicaoTipo = "produzir"; null nos demais tipos. */
        public final String recursoId;
        public final long meta;
        public final int recompensaDinheiro;

        public Missao(String id, String nome, String descricao, String condicaoTipo,
                      String recursoId, long meta, int recompensaDinheiro) {
            this.id = id;
            this.nome = nome;
            this.descricao = descricao;
            this.condicaoTipo = condicaoTipo;
            this.recursoId = recursoId;
            this.meta = meta;
            this.recompensaDinheiro = recompensaDinheiro;
        }
    }

    public static final List<Missao> MISSOES = Collections.unmodifiableList(Arrays.asList(
            new Missao("m_primeiras_tabuas", "Primeiras Tabuas",
                    "Produza 10 Tabuas na Serraria.", "produzir", "tabuas", 10, 100),
            new Missao("m_primeiras_caixas", "Caixas de Madeira",
                    "Produza 20 Caixas de Madeira.", "produzir", "caixas_madeira", 20, 250),
            new Missao("m_lucro_inicial", "Primeiro Lucro",
                    "Acumule $1.000 de lucro liquido em vendas.", "lucro", null, 1000, 200),
            new Missao("m_primeiro_funcionario", "Primeira Contratacao",
                    "Tenha 1 funcionario contratado.", "contratar", null, 1, 100),
            // Expandir: 1a parcela do anel 1 custa 250; 5 parcelas do anel 1 custam ~1.400 no total; 10 custam ~3.175.
            new Missao("m_expandir_1", "Expandindo a Fabrica",
                    "Compre 1 parcela de terreno.", "expandir", null, 1, 100),
            new Missao("m_primeira_pesquisa", "Mente Aberta",
                    "Conclua 1 pesquisa.", "pesquisar", null, 1, 200),
            new Missao("m_lingotes", "Liga Metalica",
                    "Produza 25 Lingotes.", "produzir", "lingotes", 25, 400),
            new Missao("m_ferramentas", "Ferramental",
                    "Produza 10 Ferramentas na Ferramentaria.", "produzir", "ferramentas", 10, 800),
            new Missao("m_pecas", "Pecas Metalicas",
                    "Produza 15 Pecas Metalicas.", "produzir", "pecas_metalicas", 15, 600),
            new Missao("m_alimentos", "Linha de Alimentos",
                    "Produza 20 Alimentos Processados.", "produzir", "alimentos", 20, 750),
            new Missao("m_equipe_5", "Equipe em Expansao",
                    "Tenha 5 funcionarios contratados.", "contratar", null, 5, 500),
            new Missao("m_expandir_5", "Terreno Valorizado",
                    "Compre 5 parcelas de terreno.", "expandir", null, 5, 500),
            new Missao("m_circuitos", "Circuitos Integrados",
                    "Produza 15 Circuitos na Fabrica de Circuitos.", "produzir", "circuitos", 15, 1200),
            new Missao("m_dispositivos", "Era Digital",
                    "Produza 10 Dispositivos.", "produzir", "dispositivos", 10, 2000),
            new Missao("m_pesquisador", "Pesquisador Veterano",
                    "Conclua 5 pesquisas.", "pesquisar", null, 5, 1000),
            new Missao("m_expandir_10", "Planta Industrial",
                    "Compre 10 parcelas de terreno.", "expandir", null, 10, 1000),
            new Missao("m_ligas", "Ligas Avancadas",
                    "Produza 10 Ligas Avancadas na Refinaria.", "produzir", "ligas_avancadas", 10, 2500),
            new Missao("m_lucro_alto", "Imperio Industrial",
                    "Acumule $10.000 de lucro liquido em vendas.", "lucro", null, 10000, 1500),
            new Missao("m_primeiro_robo", "Futuro Automatizado",
                    "Produza 1 Robo no Laboratorio Tec.", "produzir", "robos", 1, 4000)
    ));

    // ------------------------------------------------------------------
    // Avaliador puro de missoes (Etapa 3+)
    // valorAtualMissao devolve o numerador bruto; progressoMissao o normaliza
    // para 0..1 (limitado); missaoCompleta e valorAtual >= meta.
    // Semantica por condicaoTipo (ver a nota na secao de missoes):
    //  "produzir"  -> mapaProduzido[recursoId] (SO saida de maquinas; compras nao contam)
    //  "lucro"     -> lucroLiquido (liquido acumulado, pode ser negativo)
    //  "contratar" -> funcionarios ATUAIS
    //  "expandir"  -> parcelas compradas alem do bloco inicial
    //  "pesquisar" -> pesquisasCount (total ja compradas)
    // missao null, tipo desconhecido ou meta <= 0: completa = false, progresso = 0
    // (meta <= 0 nao existe nas missoes atuais; defesa apenas).
    // ------------------------------------------------------------------

    /**
     * Valor atual (numerador) da missao, conforme a semantica do condicaoTipo.
     * O mapa aceita contadores Integer ou Long (? extends Number).
     */
    public static double valorAtualMissao(Missao missao, Map<String, ? extends Number> mapaProduzido,
                                          double lucroLiquido, int funcionarios,
                                          int parcelas, int pesquisasCount) {
        if (missao == null || missao.condicaoTipo == null) return 0;
        if ("produzir".equals(missao.condicaoTipo)) {
            if (mapaProduzido == null || missao.recursoId == null) return 0;
            Number v = mapaProduzido.get(missao.recursoId);
            return v == null ? 0 : v.doubleValue();
        }
        if ("lucro".equals(missao.condicaoTipo)) return lucroLiquido;
        if ("contratar".equals(missao.condicaoTipo)) return funcionarios;
        if ("expandir".equals(missao.condicaoTipo)) return parcelas;
        if ("pesquisar".equals(missao.condicaoTipo)) return pesquisasCount;
        return 0;
    }

    /** true se valorAtualMissao >= meta da missao. */
    public static boolean missaoCompleta(Missao missao, Map<String, ? extends Number> mapaProduzido,
                                         double lucroLiquido, int funcionarios,
                                         int parcelas, int pesquisasCount) {
        if (missao == null || missao.meta <= 0) return false;
        return valorAtualMissao(missao, mapaProduzido, lucroLiquido, funcionarios,
                parcelas, pesquisasCount) >= missao.meta;
    }

    /** Progresso da missao normalizado para 0..1 (limitado nos dois extremos). */
    public static double progressoMissao(Missao missao, Map<String, ? extends Number> mapaProduzido,
                                         double lucroLiquido, int funcionarios,
                                         int parcelas, int pesquisasCount) {
        if (missao == null || missao.meta <= 0) return 0;
        double p = valorAtualMissao(missao, mapaProduzido, lucroLiquido, funcionarios,
                parcelas, pesquisasCount) / (double) missao.meta;
        if (p < 0) return 0;
        if (p > 1) return 1;
        return p;
    }

    // ------------------------------------------------------------------
    // Esteiras (Etapa 8) e venda manual
    // O bonus de esteira NAO entra em eficienciaMaquina: quem monta o ciclo deve
    // dividir o tempoCicloEfetivo por (1 + bonusEsteiras(adjacentes)) uma unica vez.
    // ------------------------------------------------------------------

    /** Bonus total de velocidade por esteiras adjacentes: +10% cada, teto +20% (2+). */
    public static double bonusEsteiras(int adjacentes) {
        int limitadas = Math.min(Math.max(adjacentes, 0), MAX_ESTEIRAS_ADJACENTES);
        return limitadas * BONUS_ESTEIRA_POR_ADJACENTE;
    }

    /**
     * Preco unitario da venda MANUAL no Mercado: floor(precoVendaEfetivo) com o
     * mesmo teto de 5% de bonus. Como floor(barra) < precoCompra nos 16 recursos
     * (inclusive com todas as pesquisas), vender nunca arbitra contra a compra.
     * Recurso desconhecido retorna 0.
     */
    public static int precoVendaManual(String recursoId, Set<String> pesquisasCompradas) {
        return (int) Math.floor(precoVendaEfetivo(recursoId, pesquisasCompradas));
    }

    /** Overload sem pesquisas compradas: preco de venda base (floor nao muda inteiros). */
    public static int precoVendaManual(String recursoId) {
        return precoVendaManual(recursoId, null);
    }

    // ------------------------------------------------------------------
    // Consultas uteis para integracao
    // ------------------------------------------------------------------

    public static Recurso recursoPorId(String id) {
        for (Recurso r : RECURSOS) if (r.id.equals(id)) return r;
        return null;
    }

    public static Maquina maquinaPorId(String id) {
        for (Maquina m : MAQUINAS) if (m.id.equals(id)) return m;
        return null;
    }

    public static Pesquisa pesquisaPorId(String id) {
        for (Pesquisa p : PESQUISAS) if (p.id.equals(id)) return p;
        return null;
    }

    public static Missao missaoPorId(String id) {
        for (Missao m : MISSOES) if (m.id.equals(id)) return m;
        return null;
    }

    public static List<Maquina> maquinasDaEtapa(int etapa) {
        List<Maquina> out = new ArrayList<Maquina>();
        for (Maquina m : MAQUINAS) if (m.etapa == etapa) out.add(m);
        return out;
    }

    public static List<Pesquisa> pesquisasDaEtapa(int etapa) {
        List<Pesquisa> out = new ArrayList<Pesquisa>();
        for (Pesquisa p : PESQUISAS) if (p.etapa == etapa) out.add(p);
        return out;
    }

    /** Maquinas liberadas dado o conjunto de pesquisas ja compradas (null = nenhuma). */
    public static List<Maquina> maquinasDesbloqueadas(Set<String> pesquisasCompradas) {
        List<Maquina> out = new ArrayList<Maquina>();
        for (Maquina m : MAQUINAS) {
            if (m.pesquisaNecessaria == null
                    || (pesquisasCompradas != null && pesquisasCompradas.contains(m.pesquisaNecessaria))) {
                out.add(m);
            }
        }
        return out;
    }

    /** Maquina que produz o recurso (saida), ou null se nenhuma produz (bruto) / id desconhecido. */
    public static Maquina maquinaProdutoraDe(String recursoId) {
        if (recursoId == null) return null;
        for (Maquina m : MAQUINAS) {
            if (recursoId.equals(m.saidaId)) return m;
        }
        return null;
    }

    /** true se o recurso e bruto: existe e nenhuma maquina o produz (compra-se no mercado). */
    public static boolean ehRecursoBruto(String recursoId) {
        return recursoId != null && recursoPorId(recursoId) != null && maquinaProdutoraDe(recursoId) == null;
    }

    /** Quantidade do recurso consumida por ciclo da maquina (0 se nao for insumo dela ou maquina desconhecida). */
    public static int quantidadeEntrada(String maquinaId, String recursoId) {
        Maquina m = maquinaPorId(maquinaId);
        if (m == null || recursoId == null) return 0;
        int qtd = 0;
        if (recursoId.equals(m.entradaId)) qtd += m.entradaQtd;
        if (recursoId.equals(m.entrada2Id)) qtd += m.entrada2Qtd;
        return qtd;
    }

    /** Custo em precos de compra dos insumos de 1 ciclo (para exibir margem na UI). */
    public static int custoInsumosPorCiclo(String maquinaId) {
        Maquina m = maquinaPorId(maquinaId);
        if (m == null) return 0;
        int custo = 0;
        Recurso r1 = recursoPorId(m.entradaId);
        if (r1 != null) custo += r1.precoCompra * m.entradaQtd;
        if (m.entrada2Id != null) {
            Recurso r2 = recursoPorId(m.entrada2Id);
            if (r2 != null) custo += r2.precoCompra * m.entrada2Qtd;
        }
        return custo;
    }

    /**
     * Custo INTEGRADO por unidade de um recurso: expande recursivamente a receita
     * de quem produz o recurso ate chegar aos brutos comprados no mercado
     * (nas cadeias atuais sao no maximo 2 niveis de expansao; o limite de
     * profundidade e defesa contra ciclos). Recurso sem maquina produtora
     * custa o seu precoCompra.
     */
    public static double custoIntegradoPorUnidade(String recursoId) {
        return custoIntegradoRec(recursoId, new HashSet<String>(), 0);
    }

    private static double custoIntegradoRec(String recursoId, Set<String> visitando, int profundidade) {
        if (recursoId == null) return 0;
        Recurso r = recursoPorId(recursoId);
        if (r == null) return 0;
        Maquina produtora = maquinaProdutoraDe(recursoId);
        if (produtora == null || profundidade >= 4 || !visitando.add(recursoId)) {
            return r.precoCompra;
        }
        double custo = custoIntegradoRec(produtora.entradaId, visitando, profundidade + 1)
                * produtora.entradaQtd;
        if (produtora.entrada2Id != null) {
            custo += custoIntegradoRec(produtora.entrada2Id, visitando, profundidade + 1)
                    * produtora.entrada2Qtd;
        }
        visitando.remove(recursoId);
        return custo / produtora.saidaQtd;
    }

    /**
     * Custo dos insumos de 1 ciclo valorados ao bruto (integrado), para a UI nao
     * mentir a margem: e quanto custaria SE voce produzisse os intermediarios.
     */
    public static int custoInsumosIntegradoPorCiclo(String maquinaId) {
        Maquina m = maquinaPorId(maquinaId);
        if (m == null) return 0;
        double custo = custoIntegradoPorUnidade(m.entradaId) * m.entradaQtd;
        if (m.entrada2Id != null) {
            custo += custoIntegradoPorUnidade(m.entrada2Id) * m.entrada2Qtd;
        }
        return (int) Math.round(custo);
    }

    /**
     * Valor de venda da saida de 1 ciclo, COM o bonus de pesquisas (teto de 5%).
     * Aplica-se SOMENTE ao produto que sai das suas maquinas; nunca use este
     * valor para um item comprado no mercado e revendido em seguida.
     */
    public static int valorSaidaPorCiclo(String maquinaId, Set<String> pesquisasCompradas) {
        Maquina m = maquinaPorId(maquinaId);
        if (m == null) return 0;
        Recurso r = recursoPorId(m.saidaId);
        if (r == null) return 0;
        double valor = r.precoVenda * (double) m.saidaQtd * (1.0 + bonusVendaTotal(pesquisasCompradas));
        return (int) Math.floor(valor);
    }

    /** Valor de venda da saida de 1 ciclo, sem bonus de pesquisas. */
    public static int valorSaidaPorCiclo(String maquinaId) {
        return valorSaidaPorCiclo(maquinaId, null);
    }

    /**
     * Preco de venda efetivo de 1 unidade de recurso COM bonus (retorna double
     * para nao arredondar para cima e quebrar a regra anti-arbitragem).
     * Mesmo aviso: so para produto das suas maquinas, nunca para revenda de compra.
     */
    public static double precoVendaEfetivo(String recursoId, Set<String> pesquisasCompradas) {
        Recurso r = recursoPorId(recursoId);
        if (r == null) return 0;
        return r.precoVenda * (1.0 + bonusVendaTotal(pesquisasCompradas));
    }
}
