package com.buddyapps.factorytycoon;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.DashPathEffect;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.WindowInsets;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.view.WindowManager;
import android.util.Log;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * FACTORY TYCOON — Etapas 1-6: núcleo econômico jogável.
 * Tela isométrica + produção por tick (Handler 250ms), venda automática de
 * produtos finais, mercado, equipe, pesquisas, missões e save v3.
 * Sem energia e sem empregador offline: salário/produção só com o app aberto.
 *
 * Integração: produtos finais e avaliação de missões usam os helpers do
 * GameData (ehProdutoFinal / missaoCompleta / valorAtualMissao).
 */
public class MainActivity extends Activity {

    // ---------- constantes do mundo (fonte única: GameData) ----------
    static final int WORLD = GameData.MUNDO_LARGURA;
    static final int DINHEIRO_INICIAL = GameData.DINHEIRO_INICIAL;
    static final String PREFS = "factory_tycoon";
    static final int SAVE_VERSION = 3;
    static final long TICK_MS = 120; // animações (~8 fps de invalidação bastam p/ canvas barato)

    /** Produtos finais vendidos automaticamente (fonte única: GameData). */
    static final Set<String> FINAL_PRODUCTS = GameData.PRODUTOS_FINAIS;

    // ---------- modos ----------
    static final int MODE_BUILD = 0, MODE_MOVE = 1, MODE_ROTATE = 2,
            MODE_DEMOLISH = 3, MODE_LAND = 4, MODE_CAMERA = 5;

    // ---------- catálogo construível: ids canônicos do GameData ----------
    static class MachineType {
        final GameData.Maquina def; // null p/ esteira (não consta em GameData.MAQUINAS)
        final String idF, nameF;
        final int costF;
        final String shortName;
        final int color, roof;
        MachineType(GameData.Maquina def, String shortName, int color, int roof) {
            this.def = def; this.shortName = shortName; this.color = color; this.roof = roof;
            this.idF = def.id; this.nameF = def.nome; this.costF = def.custoBase;
        }
        MachineType(String id, String name, int cost, String shortName, int color, int roof) {
            this.def = null; this.idF = id; this.nameF = name; this.costF = cost;
            this.shortName = shortName; this.color = color; this.roof = roof;
        }
        String id() { return idF; }
        String name() { return nameF; }
        int cost() { return costF; }
    }

    static final String BELT_ID = "esteira";

    final List<MachineType> catalog = new ArrayList<MachineType>();

    static String shortLabel(String id, String nome) {
        switch (id) {
            case "serraria": return "SERRARIA";
            case "fundicao": return "FUNDICAO";
            case "oficina_mecanica": return "OFICINA";
            case "montadora": return "MONTADORA";
            case "lab_tec": return "LAB TEC";
            default: return nome.toUpperCase().replace(" ", "_");
        }
    }

    static final int[] PALETTE = {0xFF6B4F2A, 0xFF2E6DA4, 0xFFB0432A, 0xFF6B3FA0, 0xFF178A7A,
            0xFF8A6D1F, 0xFF35586C, 0xFF7A3B4D, 0xFF4D6B2F, 0xFF5A4A8A, 0xFF8A5A2A};

    static int colorFor(String id) {
        switch (id) {
            case "serraria": return 0xFFC08A4E;
            case "marcenaria": return 0xFFD9A05B;
            case "fundicao": return 0xFFD96C47;
            case "oficina_mecanica": return 0xFF4A90D9;
            case "ferramentaria": return 0xFF78909C;
            case "moinho": return 0xFFF2E3C9;
            case "fabrica_alimentos": return 0xFF62CE6E;
            case "fabrica_circuitos": return 0xFF3EC6E0;
            case "montadora": return 0xFF9B6BD6;
            case "refinaria_avancada": return 0xFFB0BEC5;
            case "lab_tec": return 0xFF3FC1B0;
            default: return PALETTE[Math.abs(id.hashCode()) % PALETTE.length];
        }
    }

    static int roofFor(String id) {
        switch (id) {
            case "serraria": return 0xFF8A5A2E;
            case "marcenaria": return 0xFFA8743C;
            case "fundicao": return 0xFF8E3B26;
            case "oficina_mecanica": return 0xFF2E6DA4;
            case "ferramentaria": return 0xFF455A64;
            case "moinho": return 0xFFD9A05B;
            case "fabrica_alimentos": return 0xFF2FA84F;
            case "fabrica_circuitos": return 0xFF1B7F9E;
            case "montadora": return 0xFF6B3FA0;
            case "refinaria_avancada": return 0xFF78909C;
            case "lab_tec": return 0xFF178A7A;
            default: return PALETTE[(Math.abs(id.hashCode()) + 3) % PALETTE.length];
        }
    }

    MachineType typeById(String id) {
        for (MachineType t : catalog) if (t.id().equals(id)) return t;
        return null;
    }

    // ---------- migração de saves antigos ----------
    static final Map<String, String> ID_MIGRATION = new HashMap<String, String>();
    static final Map<String, Integer> LEGACY_COST = new HashMap<String, Integer>();
    static {
        ID_MIGRATION.put("oficina", "oficina_mecanica");
        ID_MIGRATION.put("forno", "fundicao");
        ID_MIGRATION.put("labtec", "lab_tec");
        LEGACY_COST.put("serraria", 150);
        LEGACY_COST.put("oficina", 200);
        LEGACY_COST.put("forno", 250);
        LEGACY_COST.put("montadora", 350);
        LEGACY_COST.put("labtec", 450);
    }

    static class Machine {
        String typeId; int x, y, rot;
        int custoPago;          // pago na construção + melhorias (reembolso = 50% disto)
        int nivel = 1;
        double progresso = 0;   // segundos acumulados no ciclo atual
        boolean emCiclo = false; // true = insumos consumidos, produzindo; false = ociosa
        Machine(String typeId, int x, int y, int rot, int custoPago, int nivel) {
            this.typeId = typeId; this.x = x; this.y = y; this.rot = rot;
            this.custoPago = custoPago; this.nivel = Math.max(1, Math.min(GameData.MAX_NIVEL_MAQUINA, nivel));
        }
    }

    // ---------- estado econômico ----------
    double money = DINHEIRO_INICIAL;
    boolean[][] owned = new boolean[WORLD][WORLD];
    List<Machine> machines = new ArrayList<Machine>();
    final Map<String, Integer> estoque = new HashMap<String, Integer>();
    final Map<String, Long> produzido = new HashMap<String, Long>();
    final Set<String> pesquisas = new HashSet<String>();
    int funcionarios = 0;
    final Set<String> missoesResgatadas = new HashSet<String>();
    final Set<String> compraAuto = new HashSet<String>();
    double lucroLiquido = 0;        // spec GameData: vendas − compras de mercado − salários APENAS
                                    // (construção/melhoria/pesquisa/terreno/contratação fora do contador)
    double salarioRestante = 0;     // fração de $/s ainda não cobrada (salário fracionário)
    double tempoJogo = 0;           // segundos de relógio do tick (janela de $/s)
    final List<double[]> cashEvents = new ArrayList<double[]>(); // [t, delta] p/ janela 10s
    // efeitos transitórios (não salvos): pop de construção e anel de compra de parcela
    final Map<String, Long> popAnims = new HashMap<String, Long>();   // "tipo@x,y" -> início (ms)
    final Map<String, Long> ringAnims = new HashMap<String, Long>();  // "x,y" -> início (ms)
    boolean saveBloqueado = false;  // save futuro/desconhecido: nunca sobrescrever

    int mode = MODE_BUILD;
    MachineType buildType = null;
    Machine selected = null;

    // ---------- UI ----------
    TextView moneyView, cashView, stockView, statusView;
    String[] modeHints;
    LinearLayout catalogRow;
    Button[] modeButtons = new Button[6];
    Button[] catalogButtons = new Button[0];
    GameView gameView;
    LinearLayout panelRoot, panelBody;
    TextView panelTitle;
    final Map<String, TextView> marketStockViews = new HashMap<String, TextView>();
    Machine cardMachine = null;
    TextView cardInfoView = null;

    SharedPreferences prefs;
    final Handler tickHandler = new Handler(Looper.getMainLooper());
    long lastTickMs = 0;
    final Runnable tickRunnable = new Runnable() {
        @Override public void run() {
            long now = System.currentTimeMillis();
            double dt = (now - lastTickMs) / 1000.0;
            lastTickMs = now;
            if (dt < 0) dt = 0; if (dt > 1.0) dt = 1.0; // app suspenso não avança produção
            doTick(dt);
            tickHandler.postDelayed(this, TICK_MS);
        }
    };

    void startTicking() {
        lastTickMs = System.currentTimeMillis();
        tickHandler.removeCallbacks(tickRunnable);
        tickHandler.postDelayed(tickRunnable, TICK_MS);
    }
    void stopTicking() { tickHandler.removeCallbacks(tickRunnable); }

    @Override protected void onResume() { super.onResume(); startTicking(); }
    @Override protected void onPause() { super.onPause(); stopTicking(); save(); }

    // ---------- helpers de regra ----------
    Machine machineAt(int x, int y) {
        for (Machine m : machines) if (m.x == x && m.y == y) return m;
        return null;
    }

    String machineName(Machine m) {
        if (BELT_ID.equals(m.typeId)) return "Esteira";
        GameData.Maquina d = GameData.maquinaPorId(m.typeId);
        return d != null ? d.nome : m.typeId;
    }

    boolean isBelt(Machine m) { return m != null && BELT_ID.equals(m.typeId); }

    int esteirasAdjacentes(Machine m) {
        int n = 0;
        int[][] d = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        for (int[] v : d) {
            Machine nb = inWorld(m.x + v[0], m.y + v[1]) ? machineAt(m.x + v[0], m.y + v[1]) : null;
            if (isBelt(nb)) n++;
        }
        return n;
    }

    /** Tempo de ciclo efetivo com nível, funcionários, pesquisas E bônus de esteiras (ao vivo). */
    double cicloEfetivo(Machine m) {
        GameData.Maquina def = GameData.maquinaPorId(m.typeId);
        if (def == null) return -1;
        double base = GameData.tempoCicloEfetivo(def.id, m.nivel, funcsPerMachine(), pesquisas);
        if (base <= 0) base = def.tempoCicloSegundos;
        double bonus = GameData.bonusEsteiras(esteirasAdjacentes(m));
        return base / (1.0 + bonus);
    }

    String recursoNome(String id) {
        GameData.Recurso r = GameData.recursoPorId(id);
        return r != null ? r.nome : id;
    }

    boolean inWorld(int x, int y) { return x >= 0 && y >= 0 && x < WORLD && y < WORLD; }

    boolean isAdjacentToOwned(int x, int y) {
        int[][] d = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        for (int[] v : d) {
            int nx = x + v[0], ny = y + v[1];
            if (inWorld(nx, ny) && owned[nx][ny]) return true;
        }
        return false;
    }

    /** Única fórmula de terra (GameData): custoParcela(anel, ordemNoAnel). */
    int landCost(int x, int y) {
        int anel = GameData.anelDaParcela(x, y);
        if (anel < 1) return 0;
        int ordem = 0;
        for (int i = 0; i < WORLD; i++) for (int j = 0; j < WORLD; j++)
            if (owned[i][j] && GameData.anelDaParcela(i, j) == anel) ordem++;
        return GameData.custoParcela(anel, ordem);
    }

    int parcelasCompradas() {
        int n = 0;
        for (int i = 0; i < WORLD; i++) for (int j = 0; j < WORLD; j++) if (owned[i][j]) n++;
        return Math.max(0, n - GameData.PARCELA_INICIAL_LADO * GameData.PARCELA_INICIAL_LADO);
    }

    boolean canBuildAt(int x, int y) {
        return inWorld(x, y) && owned[x][y] && machineAt(x, y) == null;
    }

    int getStock(String id) { Integer v = estoque.get(id); return v == null ? 0 : v; }
    void addStock(String id, int q) { estoque.put(id, getStock(id) + q); }
    long getProduzido(String id) { Long v = produzido.get(id); return v == null ? 0L : v; }

    int funcsPerMachine() {
        int produtores = 0;
        for (Machine m : machines) if (!isBelt(m)) produtores++;
        return produtores == 0 ? 0 : funcionarios / produtores;
    }

    void cash(double delta) { cashEvents.add(new double[]{tempoJogo, delta}); }

    double cashPerSecond() {
        double sum = 0;
        Iterator<double[]> it = cashEvents.iterator();
        while (it.hasNext()) {
            double[] e = it.next();
            if (tempoJogo - e[0] > 10.0) it.remove();
            else sum += e[1];
        }
        return sum / 10.0;
    }

    static String fmt$(int v) {
        String s = String.valueOf(v), out = "";
        for (int i = 0; i < s.length(); i++) {
            if (i > 0 && (s.length() - i) % 3 == 0) out += ".";
            out += s.charAt(i);
        }
        return "$ " + out;
    }

    String fmtMoney() { return fmt$((int) Math.floor(money)); }

    String fmtFlow(double v) {
        long r = Math.round(v);
        return (r >= 0 ? "+$" : "-$") + Math.abs(r) + "/s";
    }

    void toast(String msg) { Toast.makeText(this, msg, Toast.LENGTH_SHORT).show(); }
    void setStatus(String s) { if (statusView != null) statusView.setText(s); }

    void updateMoney() {
        if (moneyView != null) moneyView.setText(fmtMoney());
        if (cashView != null) cashView.setText(fmtFlow(cashPerSecond()));
        if (stockView != null) {
            int tot = 0;
            for (Integer q : estoque.values()) tot += q;
            stockView.setText("📦 " + tot);
        }
    }

    // ---------- persistência (v3; migra v1/v2) ----------
    void save() {
        if (saveBloqueado) return; // ressalva Revisor 4: save futuro nunca é sobrescrito
        StringBuilder p = new StringBuilder();
        for (int x = 0; x < WORLD; x++) for (int y = 0; y < WORLD; y++)
            if (owned[x][y]) p.append(x).append(",").append(y).append(";");
        StringBuilder m = new StringBuilder();
        for (Machine mc : machines)
            m.append(mc.typeId).append(",").append(mc.x).append(",").append(mc.y).append(",")
             .append(mc.rot).append(",").append(mc.custoPago).append(",").append(mc.nivel)
             .append(",").append(mc.emCiclo ? 1 : 0).append(",").append(mc.progresso).append("|");
        prefs.edit()
                .putInt("save_version", SAVE_VERSION)
                .putString("money", String.valueOf(money))
                .putString("parcels", p.toString())
                .putString("machines", m.toString())
                .putString("estoque", mapIntToString(estoque))
                .putString("produzido", mapLongToString(produzido))
                .putString("pesquisas", joinSet(pesquisas))
                .putString("missoes", joinSet(missoesResgatadas))
                .putString("autobuy", joinSet(compraAuto))
                .putInt("funcionarios", funcionarios)
                .putString("lucro", String.valueOf(lucroLiquido))
                .apply();
    }

    static String mapIntToString(Map<String, Integer> map) {
        StringBuilder s = new StringBuilder();
        for (Map.Entry<String, Integer> e : map.entrySet())
            if (e.getValue() != null && e.getValue() != 0) s.append(e.getKey()).append("=").append(e.getValue()).append(";");
        return s.toString();
    }
    static String mapLongToString(Map<String, Long> map) {
        StringBuilder s = new StringBuilder();
        for (Map.Entry<String, Long> e : map.entrySet())
            if (e.getValue() != null && e.getValue() != 0) s.append(e.getKey()).append("=").append(e.getValue()).append(";");
        return s.toString();
    }
    static String joinSet(Set<String> set) {
        StringBuilder s = new StringBuilder();
        for (String v : set) s.append(v).append(";");
        return s.toString();
    }

    void load() {
        int version = prefs.getInt("save_version", 1); // ausente = legado v1
        if (version < 1 || version > SAVE_VERSION) {
            saveBloqueado = true;
            toast("Save de versão futura/desconhecida — não será sobrescrito.");
            return;
        }
        money = GameData.DINHEIRO_INICIAL;
        try {
            money = Double.parseDouble(prefs.getString("money", null));
        } catch (Exception ignored) {
            money = prefs.getInt("money", DINHEIRO_INICIAL); // v1/v2 gravavam int
        }
        if (money < 0 || Double.isNaN(money)) money = 0;

        String p = prefs.getString("parcels", null);
        if (p == null) {
            for (int x = GameData.PARCELA_INICIAL_X; x < GameData.PARCELA_INICIAL_X + GameData.PARCELA_INICIAL_LADO; x++)
                for (int y = GameData.PARCELA_INICIAL_Y; y < GameData.PARCELA_INICIAL_Y + GameData.PARCELA_INICIAL_LADO; y++)
                    if (inWorld(x, y)) owned[x][y] = true;
        } else {
            for (String s : p.split(";")) {
                if (s.isEmpty()) continue;
                try {
                    String[] a = s.split(",");
                    int x = Integer.parseInt(a[0]), y = Integer.parseInt(a[1]);
                    if (inWorld(x, y)) owned[x][y] = true;
                } catch (RuntimeException ignored) { }
            }
        }

        String m = prefs.getString("machines", "");
        if (m != null) for (String s : m.split("\\|")) {
            if (s.isEmpty()) continue;
            try {
                String[] a = s.split(",");
                if (a.length < 4) continue;
                String rawId = a[0];
                String id = ID_MIGRATION.containsKey(rawId) ? ID_MIGRATION.get(rawId) : rawId;
                GameData.Maquina def = GameData.maquinaPorId(id);
                boolean belt = BELT_ID.equals(id);
                if (def == null && !belt) continue; // id desconhecido: ignorada, sem fallback silencioso
                // (esteira não está em GameData.MAQUINAS, mas é tipo construível válido)
                int x = Integer.parseInt(a[1]), y = Integer.parseInt(a[2]);
                if (!inWorld(x, y) || machineAt(x, y) != null) continue;
                int rot = Integer.parseInt(a[3]) & 3;
                int custoPago;
                if (a.length >= 5) custoPago = Math.max(0, Integer.parseInt(a[4]));
                else {
                    Integer legacy = LEGACY_COST.get(rawId);
                    custoPago = legacy != null ? legacy : (def != null ? def.custoBase : GameData.ESTEIRA_CUSTO);
                }
                int nivel = a.length >= 6 ? Integer.parseInt(a[5]) : 1;
                Machine mc = new Machine(id, x, y, rot, custoPago, nivel);
                // ciclo em andamento (v3+): retoma de onde parou; saves v1/v2 = ociosa, progresso 0
                if (a.length >= 7) mc.emCiclo = Integer.parseInt(a[6]) != 0;
                if (a.length >= 8) mc.progresso = Math.max(0, Double.parseDouble(a[7]));
                machines.add(mc);
            } catch (RuntimeException ignored) { }
        }

        parseIntMap(prefs.getString("estoque", ""), estoque);
        parseLongMap(prefs.getString("produzido", ""), produzido);
        parseSet(prefs.getString("pesquisas", ""), pesquisas, true);
        parseSet(prefs.getString("missoes", ""), missoesResgatadas, false);
        parseSet(prefs.getString("autobuy", ""), compraAuto, true);
        // Expurga produtos finais do auto-buy (comprar p/ vender no mesmo tick drenava saldo).
        for (String id : new ArrayList<String>(compraAuto))
            if (GameData.ehProdutoFinal(id)) compraAuto.remove(id);
        funcionarios = Math.max(0, Math.min(GameData.MAX_FUNCIONARIOS, prefs.getInt("funcionarios", 0)));
        try { lucroLiquido = Double.parseDouble(prefs.getString("lucro", "0")); }
        catch (Exception ignored) { lucroLiquido = 0; }
    }

    void parseIntMap(String s, Map<String, Integer> out) {
        if (s == null) return;
        for (String e : s.split(";")) {
            if (e.isEmpty()) continue;
            try {
                String[] a = e.split("=");
                if (GameData.recursoPorId(a[0]) != null)
                    out.put(a[0], Math.max(0, Integer.parseInt(a[1])));
            } catch (RuntimeException ignored) { }
        }
    }
    void parseLongMap(String s, Map<String, Long> out) {
        if (s == null) return;
        for (String e : s.split(";")) {
            if (e.isEmpty()) continue;
            try {
                String[] a = e.split("=");
                if (GameData.recursoPorId(a[0]) != null)
                    out.put(a[0], Math.max(0L, Long.parseLong(a[1])));
            } catch (RuntimeException ignored) { }
        }
    }
    /** kind=true: ids de pesquisa/recurso validados; false: ids de missão. */
    void parseSet(String s, Set<String> out, boolean pesquisaOuRecurso) {
        if (s == null) return;
        for (String e : s.split(";")) {
            if (e.isEmpty()) continue;
            boolean ok = pesquisaOuRecurso
                    ? (GameData.pesquisaPorId(e) != null || GameData.recursoPorId(e) != null)
                    : GameData.missaoPorId(e) != null;
            if (ok) out.add(e);
        }
    }

    // ---------- catálogo (filtrado por pesquisas) ----------
    void buildCatalog() {
        catalog.clear();
        Set<String> unlocked = new HashSet<String>();
        for (GameData.Maquina md : GameData.maquinasDesbloqueadas(pesquisas)) unlocked.add(md.id);
        for (GameData.Maquina def : GameData.MAQUINAS) {
            if (!unlocked.contains(def.id)) continue;
            catalog.add(new MachineType(def, shortLabel(def.id, def.nome), colorFor(def.id), roofFor(def.id)));
        }
        // Esteira: entra no catálogo só com a pesquisa de automação do GameData.
        if (pesquisas.contains(GameData.ESTEIRA_PESQUISA)) {
            catalog.add(new MachineType(BELT_ID, "Esteira", GameData.ESTEIRA_CUSTO, "ESTEIRA", 0xFF455A64, 0xFF78909C));
        }
        boolean buildStillThere = false;
        for (MachineType t : catalog) if (buildType != null && t.id().equals(buildType.id())) { buildType = t; buildStillThere = true; }
        if (!buildStillThere) buildType = catalog.isEmpty() ? null : catalog.get(0);
    }

    void rebuildCatalogButtons() {
        buildCatalog();
        if (catalogRow == null) return;
        catalogRow.removeAllViews();
        catalogButtons = new Button[catalog.size()];
        for (int i = 0; i < catalog.size(); i++) {
            final MachineType t = catalog.get(i);
            Button b = makeBigButton(t.name() + "\n" + fmt$(t.cost()));
            b.setMinHeight(dp(52));
            b.setMinWidth(dp(92));
            b.setTextSize(12.5f);
            b.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { buildType = t; refreshButtons(); gameView.invalidate(); }
            });
            catalogButtons[i] = b;
            catalogRow.addView(b);
        }
        refreshButtons();
    }

    // ---------- tick de produção ----------
    void doTick(double dt) {
        tempoJogo += dt;

        // salários (fracionários acumulam; cobra $ inteiros; saldo nunca abaixo de 0)
        if (funcionarios > 0) {
            salarioRestante += GameData.salarioTotalPorSegundo(funcionarios) * dt;
            long pay = (long) Math.floor(salarioRestante);
            if (pay > money) pay = (long) Math.floor(money);
            if (pay > 0) {
                money -= pay; lucroLiquido -= pay; cash(-pay);
                salarioRestante -= pay;
            }
            if (money < 0.0001) { money = 0; salarioRestante = 0; } // sem dinheiro: dívida não persiste
        }

        // compra automática (requer p_logistica): mantém recurso em >=10, lotes de 10
        if (pesquisas.contains("p_logistica")) {
            for (String id : new ArrayList<String>(compraAuto)) {
                if (GameData.ehProdutoFinal(id)) { compraAuto.remove(id); continue; } // nunca auto-comprar final
                if (getStock(id) >= 10) continue;
                GameData.Recurso r = GameData.recursoPorId(id);
                if (r == null) continue;
                int cost = r.precoCompra * 10;
                if (money >= cost) {
                    money -= cost; lucroLiquido -= cost; cash(-cost);
                    addStock(id, 10);
                }
            }
        }

        // produção: consome insumos do estoque global no início do ciclo
        for (Machine mc : machines) {
            if (isBelt(mc)) continue; // esteira persiste como máquina, mas não produz
            GameData.Maquina def = GameData.maquinaPorId(mc.typeId);
            if (def == null) continue;
            if (!mc.emCiclo) {
                if (tryConsumeInputs(def)) { mc.emCiclo = true; mc.progresso = 0; }
                else continue;
            }
            double ciclo = cicloEfetivo(mc);
            mc.progresso += dt;
            if (mc.progresso >= ciclo) {
                addStock(def.saidaId, def.saidaQtd);
                produzido.put(def.saidaId, getProduzido(def.saidaId) + def.saidaQtd);
                mc.emCiclo = false; mc.progresso = 0;
            }
        }

        // venda automática: todos os produtos finais em estoque, a cada tick (FLOOR por unidade)
        for (String id : FINAL_PRODUCTS) {
            if (!GameData.ehProdutoFinal(id)) continue;
            int q = getStock(id);
            if (q <= 0) continue;
            int unit = (int) Math.floor(GameData.precoVendaEfetivo(id, pesquisas));
            int rev = unit * q;
            if (rev <= 0) continue;
            money += rev; lucroLiquido += rev; cash(rev);
            estoque.put(id, 0);
        }

        updateMoney();
        updateMarketStockViews();
        updateMachineCard();
        if (gameView != null) gameView.invalidate();
    }

    boolean tryConsumeInputs(GameData.Maquina def) {
        if (getStock(def.entradaId) < def.entradaQtd) return false;
        if (def.entrada2Id != null && getStock(def.entrada2Id) < def.entrada2Qtd) return false;
        addStock(def.entradaId, -def.entradaQtd);
        if (def.entrada2Id != null) addStock(def.entrada2Id, -def.entrada2Qtd);
        return true;
    }

    /** Demolir máquina em ciclo devolve os insumos já consumidos ao estoque global. */
    void refundInputsIfRunning(Machine m) {
        if (m == null || !m.emCiclo) return;
        GameData.Maquina def = GameData.maquinaPorId(m.typeId);
        if (def == null) return;
        addStock(def.entradaId, def.entradaQtd);
        if (def.entrada2Id != null) addStock(def.entrada2Id, def.entrada2Qtd);
    }

    boolean buyResource(String id, int qty) {
        GameData.Recurso r = GameData.recursoPorId(id);
        if (r == null) return false;
        int cost = r.precoCompra * qty;
        if (money < cost) { toast("Saldo insuficiente: precisa de " + fmt$(cost) + "."); return false; }
        money -= cost; lucroLiquido -= cost; cash(-cost);
        addStock(id, qty);
        save(); updateMoney(); updateMarketStockViews();
        return true;
    }

    /** Venda manual: min(estoque,n) ao precoVendaManual (floor). NÃO toca produzido[]. */
    boolean sellResource(String id, int qty) {
        int unit = GameData.precoVendaManual(id, pesquisas);
        int sold = Math.min(getStock(id), qty);
        if (sold <= 0) { toast("Sem estoque de " + recursoNome(id) + "."); return false; }
        int rev = unit * sold;
        addStock(id, -sold);
        money += rev; lucroLiquido += rev; cash(rev);
        save(); updateMoney(); updateMarketStockViews();
        return true;
    }

    // ---------- missões (avaliador puro do GameData) ----------
    long missaoAtual(GameData.Missao ms) {
        return (long) Math.floor(GameData.valorAtualMissao(ms, produzido, lucroLiquido,
                funcionarios, parcelasCompradas(), pesquisas.size()));
    }

    boolean missaoCompleta(GameData.Missao ms) {
        return GameData.missaoCompleta(ms, produzido, lucroLiquido,
                funcionarios, parcelasCompradas(), pesquisas.size());
    }

    String missaoProgressoTexto(GameData.Missao ms) {
        long atual = missaoAtual(ms);
        String a = "lucro".equals(ms.condicaoTipo) ? fmt$((int) Math.max(0, atual)) : String.valueOf(Math.max(0, atual));
        String meta = "lucro".equals(ms.condicaoTipo) ? fmt$((int) ms.meta) : String.valueOf(ms.meta);
        return a + " / " + meta;
    }

    // ---------- UI ----------
    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (getActionBar() != null) getActionBar().hide(); // HUD próprio mostra o saldo; título só roubaria altura
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        load();
        buildCatalog();

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xFF14202B);
        // Edge-to-edge (Android 15+): padding da raiz = insets das barras do sistema,
        // senão HUD/status e o cabeçalho do painel desenham sob elas e ficam intocáveis.
        if (Build.VERSION.SDK_INT >= 30) {
            root.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
                @Override public WindowInsets onApplyWindowInsets(View v, WindowInsets insets) {
                    android.graphics.Insets status = insets.getInsets(WindowInsets.Type.statusBars());
                    android.graphics.Insets nav = insets.getInsets(WindowInsets.Type.navigationBars());
                    v.setPadding(nav.left, status.top, nav.right, nav.bottom);
                    return insets; // não consome: sem duplicar padding em despachos seguintes
                }
            });
        } else {
            root.setPadding(0, dp(28), 0, dp(16)); // fallback API <30: padding fixo seguro
        }

        // HUD superior (toque abre o Mercado)
        LinearLayout hud = new LinearLayout(this);
        hud.setOrientation(LinearLayout.HORIZONTAL);
        hud.setBackgroundResource(R.drawable.bg_hud_bar);
        hud.setPadding(dp(10), dp(8), dp(10), dp(8));
        hud.setGravity(Gravity.TOP);
        hud.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showMarket(); }
        });
        moneyView = new TextView(this);
        moneyView.setTextColor(0xFFFFD54A);
        moneyView.setTextSize(20);
        moneyView.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        moneyView.setSingleLine(true);
        moneyView.setMinWidth(dp(120));
        moneyView.setText(fmtMoney()); // texto já no nascimento: nunca HUD em branco
        moneyView.setBackgroundResource(R.drawable.bg_chip_money);
        moneyView.setPadding(dp(10), dp(4), dp(10), dp(4));
        hud.addView(moneyView, new LinearLayout.LayoutParams(-2, -2));
        cashView = new TextView(this);
        cashView.setTextColor(0xFF8FE38F);
        cashView.setTextSize(15);
        cashView.setSingleLine(true);
        cashView.setMinWidth(dp(76));
        cashView.setPadding(dp(10), dp(4), dp(10), dp(4));
        cashView.setBackgroundResource(R.drawable.bg_chip_green);
        cashView.setText(fmtFlow(0));
        hud.addView(cashView, new LinearLayout.LayoutParams(-2, -2));
        stockView = new TextView(this);
        stockView.setTextColor(0xFFBFE3FF);
        stockView.setTextSize(15);
        stockView.setSingleLine(true);
        stockView.setPadding(dp(10), dp(4), dp(10), dp(4));
        stockView.setBackgroundResource(R.drawable.bg_hud_chip);
        stockView.setText("📦 0");
        stockView.setMinWidth(dp(96)); // largura pelo conteúdo, sem esticar na HUD
        hud.addView(stockView, new LinearLayout.LayoutParams(-2, -2));
        hud.addView(new View(this), new LinearLayout.LayoutParams(0, dp(2), 1f)); // espaçador: altura EXPLÍCITA mínima (wrap_content inflava o HUD neste aparelho)
        Button gearBtn = makeBigButton("⚙");
        gearBtn.setBackgroundResource(R.drawable.bg_icon_btn);
        gearBtn.setTextSize(18);
        gearBtn.setPadding(0, 0, 0, 0);
        gearBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showSettings(); }
        });
        hud.addView(gearBtn, new LinearLayout.LayoutParams(dp(52), dp(52))); // quadrado exato
        root.addView(hud, new LinearLayout.LayoutParams(-1, -2));

        statusView = new TextView(this);
        statusView.setTextColor(0xFFBFE3FF);
        statusView.setTextSize(14);
        statusView.setPadding(dp(10), dp(5), dp(10), dp(5));
        statusView.setBackgroundColor(0xFF182938);
        root.addView(statusView, new LinearLayout.LayoutParams(-1, -2));

        modeHints = new String[]{
                "Construir: escolha a máquina e toque numa parcela livre.",
                "Mover: toque numa máquina e depois no destino.",
                "Girar: toque numa máquina para girar 90°.",
                "Demolir: toque numa máquina (reembolso de 50% do custoPago).",
                "Terreno: toque numa parcela vizinha para comprar.",
                "Câmera: arraste para mover; +/− ou pinça p/ zoom. Toque numa máquina p/ inspecionar."};

        // área do jogo com painel sobreposto
        FrameLayout gameFrame = new FrameLayout(this);
        gameView = new GameView(this);
        gameFrame.addView(gameView, new FrameLayout.LayoutParams(-1, -1));

        panelRoot = new LinearLayout(this);
        panelRoot.setOrientation(LinearLayout.VERTICAL);
        panelRoot.setBackgroundResource(R.drawable.bg_panel);
        LinearLayout panelHeader = new LinearLayout(this);
        panelHeader.setOrientation(LinearLayout.HORIZONTAL);
        panelHeader.setBackgroundResource(R.drawable.bg_panel_header);
        panelHeader.setPadding(dp(10), dp(6), dp(6), dp(6));
        panelTitle = new TextView(this);
        panelTitle.setTextColor(Color.WHITE);
        panelTitle.setTextSize(18);
        panelTitle.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        panelHeader.addView(panelTitle, new LinearLayout.LayoutParams(0, -2, 1f));
        Button closeBtn = makeBigButton("✕ Fechar");
        closeBtn.setBackgroundResource(R.drawable.bg_button_gold);
        closeBtn.setTextColor(0xFF14202B);
        closeBtn.setMinWidth(dp(80));
        closeBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { closePanel(); }
        });
        panelHeader.addView(closeBtn);
        panelRoot.addView(panelHeader, new LinearLayout.LayoutParams(-1, -2));
        ScrollView panelScroll = new ScrollView(this);
        panelBody = new LinearLayout(this);
        panelBody.setOrientation(LinearLayout.VERTICAL);
        panelBody.setPadding(dp(10), dp(8), dp(10), dp(12));
        panelScroll.addView(panelBody);
        panelRoot.addView(panelScroll, new LinearLayout.LayoutParams(-1, 0, 1f));
        panelRoot.setVisibility(View.GONE);
        gameFrame.addView(panelRoot, new FrameLayout.LayoutParams(-1, -1));
        root.addView(gameFrame, new LinearLayout.LayoutParams(-1, 0, 1f));

        // catálogo de construção
        HorizontalScrollView catalogScroll = new HorizontalScrollView(this);
        catalogScroll.setBackgroundColor(0xFF1D2F3F);
        catalogRow = new LinearLayout(this);
        catalogRow.setOrientation(LinearLayout.HORIZONTAL);
        catalogRow.setPadding(dp(6), dp(6), dp(6), dp(6));
        catalogScroll.addView(catalogRow);
        root.addView(catalogScroll, new LinearLayout.LayoutParams(-1, -2));

        // barra inferior de ferramentas
        HorizontalScrollView toolbarScroll = new HorizontalScrollView(this);
        toolbarScroll.setBackgroundColor(0x00000000);
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setBackgroundResource(R.drawable.bg_dock);
        bar.setPadding(dp(8), dp(6), dp(8), dp(6));
        final String[] labels = {"🔨 Construir", "✋ Mover", "🔄 Girar", "💥 Demolir", "🌍 Terreno", "🎥 Câmera"};
        for (int i = 0; i < labels.length; i++) {
            final int m = i;
            Button b = makeBigButton(labels[i]);
            b.setMinHeight(dp(48));
            b.setMinWidth(dp(80));
            b.setTextSize(12.5f);
            b.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { setMode(m); }
            });
            modeButtons[i] = b;
            bar.addView(b);
        }
        addPanelButton(bar, "🛒 Mercado", R.drawable.bg_button_green, new View.OnClickListener() {
            @Override public void onClick(View v) { showMarket(); }
        });
        addPanelButton(bar, "👥 Equipe", R.drawable.bg_button_orange, new View.OnClickListener() {
            @Override public void onClick(View v) { showTeam(); }
        });
        addPanelButton(bar, "🔬 Pesquisas", R.drawable.bg_button_blue, new View.OnClickListener() {
            @Override public void onClick(View v) { showResearch(); }
        });
        addPanelButton(bar, "🏆 Missões", R.drawable.bg_button_purple, new View.OnClickListener() {
            @Override public void onClick(View v) { showMissions(); }
        });
        addPanelButton(bar, "⚙ Config", R.drawable.bg_button_dark, new View.OnClickListener() {
            @Override public void onClick(View v) { showSettings(); }
        });
        Button zoomIn = makeBigButton("＋");
        zoomIn.setBackgroundResource(R.drawable.bg_icon_btn);
        zoomIn.setMinimumWidth(dp(52));
        zoomIn.setMinHeight(dp(48));
        zoomIn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { gameView.zoomBy(1.25f); }
        });
        bar.addView(zoomIn);
        Button zoomOut = makeBigButton("－");
        zoomOut.setBackgroundResource(R.drawable.bg_icon_btn);
        zoomOut.setMinimumWidth(dp(52));
        zoomOut.setMinHeight(dp(48));
        zoomOut.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { gameView.zoomBy(0.8f); }
        });
        bar.addView(zoomOut);
        toolbarScroll.addView(bar);
        root.addView(toolbarScroll, new LinearLayout.LayoutParams(-1, -2));

        setContentView(root);
        if (Build.VERSION.SDK_INT >= 30) root.requestApplyInsets();
        rebuildCatalogButtons();
        setStatus(saveBloqueado ? "Save de outra versão detectado — nada será sobrescrito." : modeHints[MODE_BUILD]);
        refreshButtons();
        updateMoney();
        gameView.setFocusableInTouchMode(true);
        gameView.requestFocus(); // teclado (PC) vai para o canvas
    }

    void setMode(int m) {
        mode = m;
        if (m == MODE_BUILD || m == MODE_LAND) selected = null;
        else if (m == MODE_MOVE) closePanel();
        String hint = modeHints != null ? modeHints[m] : "";
        setStatus(hint + (selected != null && m != MODE_BUILD && m != MODE_LAND
                ? " " + machineName(selected) + " continua selecionada." : ""));
        refreshButtons();
        if (gameView != null) gameView.invalidate();
    }

    @Override public void onBackPressed() {
        if (panelRoot != null && panelRoot.getVisibility() == View.VISIBLE) { closePanel(); return; }
        super.onBackPressed();
    }

    /** Teclado (PC): setas/WASD pan, +/− zoom, ESC fecha painel, 1–6 modos, C recentraliza. */
    @Override public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (gameView == null) return super.onKeyDown(keyCode, event);
        switch (keyCode) {
            case KeyEvent.KEYCODE_DPAD_RIGHT: case KeyEvent.KEYCODE_D: gameView.panTiles(1, 0); return true;
            case KeyEvent.KEYCODE_DPAD_LEFT: case KeyEvent.KEYCODE_A: gameView.panTiles(-1, 0); return true;
            case KeyEvent.KEYCODE_DPAD_DOWN: case KeyEvent.KEYCODE_S: gameView.panTiles(0, 1); return true;
            case KeyEvent.KEYCODE_DPAD_UP: case KeyEvent.KEYCODE_W: gameView.panTiles(0, -1); return true;
            case KeyEvent.KEYCODE_PLUS: case KeyEvent.KEYCODE_EQUALS:
            case KeyEvent.KEYCODE_NUMPAD_ADD: gameView.zoomBy(1.2f); return true;
            case KeyEvent.KEYCODE_MINUS: case KeyEvent.KEYCODE_NUMPAD_SUBTRACT: gameView.zoomBy(0.84f); return true;
            case KeyEvent.KEYCODE_ESCAPE:
                if (panelRoot != null && panelRoot.getVisibility() == View.VISIBLE) { closePanel(); return true; }
                return false;
            case KeyEvent.KEYCODE_C: gameView.recenter(); return true;
            default:
                if (keyCode >= KeyEvent.KEYCODE_1 && keyCode <= KeyEvent.KEYCODE_6) {
                    setMode(keyCode - KeyEvent.KEYCODE_1); return true;
                }
                return super.onKeyDown(keyCode, event);
        }
    }

    void addPanelButton(LinearLayout bar, String label, int bgRes, View.OnClickListener l) {
        Button b = makeBigButton(label);
        b.setMinWidth(dp(64));
        b.setMinHeight(dp(48));
        b.setTextSize(12.5f);
        b.setBackgroundResource(bgRes);
        b.setOnClickListener(l);
        bar.addView(b);
    }

    int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density + 0.5f); }

    Button makeBigButton(String label) {
        Button b = new Button(this);
        b.setText(label);
        b.setTextSize(14);
        b.setAllCaps(false);
        b.setBackgroundResource(R.drawable.bg_button_dark);
        b.setTextColor(Color.WHITE);
        b.setMinHeight(dp(52));
        b.setMinWidth(dp(104));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.setMargins(dp(3), 0, dp(3), 0);
        b.setLayoutParams(lp);
        return b;
    }

    void refreshButtons() {
        for (int i = 0; i < modeButtons.length; i++) {
            if (modeButtons[i] == null) continue;
            boolean on = (i == mode);
            modeButtons[i].setBackgroundResource(on ? R.drawable.bg_tool_selected : R.drawable.bg_tool);
            modeButtons[i].setTextColor(on ? 0xFF14202B : Color.WHITE);
        }
        if (catalogRow != null && catalogRow.getParent() != null) {
            ((View) catalogRow.getParent()).setVisibility(mode == MODE_BUILD ? View.VISIBLE : View.GONE);
        }
        for (int i = 0; i < catalogButtons.length; i++) {
            if (catalogButtons[i] == null || i >= catalog.size()) continue;
            boolean on = catalog.get(i) == buildType;
            catalogButtons[i].setBackgroundResource(on ? R.drawable.bg_button_gold : R.drawable.bg_button_blue);
            catalogButtons[i].setTextColor(on ? 0xFF14202B : Color.WHITE);
        }
    }

    // ---------- painéis ----------
    void openPanel(String title) {
        cardMachine = null; cardInfoView = null;
        marketStockViews.clear();
        panelBody.removeAllViews();
        panelTitle.setText(title);
        panelTitle.setTextColor(Color.WHITE); // card da máquina sobrescreve p/ dourado 20sp
        panelTitle.setTextSize(18);
        panelRoot.setVisibility(View.VISIBLE);
    }

    void closePanel() {
        cardMachine = null; cardInfoView = null;
        marketStockViews.clear();
        if (panelRoot != null) panelRoot.setVisibility(View.GONE);
    }

    TextView panelText(String s, int size, int color) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(size);
        t.setTextColor(color);
        t.setPadding(dp(6), dp(7), dp(6), dp(7));
        return t;
    }

    LinearLayout panelRow() {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setPadding(0, dp(4), 0, dp(4));
        return r;
    }

    Button smallButton(String label) {
        Button b = makeBigButton(label);
        b.setMinWidth(dp(54));
        b.setMinHeight(dp(48));
        b.setTextSize(13);
        b.setBackgroundResource(R.drawable.bg_button_blue);
        return b;
    }

    /** Aplica o visual de desabilitado quando o botão não pode ser usado. */
    void styleEnabled(Button b, boolean enabled, int enabledBg) {
        b.setEnabled(enabled);
        b.setBackgroundResource(enabled ? enabledBg : R.drawable.bg_button_disabled);
        b.setTextColor(enabled ? Color.WHITE : 0xFFD5DBE1);
    }

    void updateMarketStockViews() {
        for (Map.Entry<String, TextView> e : marketStockViews.entrySet())
            e.getValue().setText("Estoque: " + getStock(e.getKey()));
    }

    void showMarket() {
        openPanel("🛒 Mercado & Estoque");
        panelBody.addView(panelText("Saldo: " + fmtMoney() + "   •   " + fmtFlow(cashPerSecond()), 16, 0xFFFFD54A));
        boolean autoOk = pesquisas.contains("p_logistica");
        panelBody.addView(panelText(autoOk
                ? "Compra automática ativa (mínimo 10, lotes de 10) nos itens ligados."
                : "Pesquise Logística (p_logistica) para ligar a compra automática.", 13, 0xFFBFE3FF));
        for (final GameData.Recurso r : GameData.RECURSOS) {
            LinearLayout row = panelRow();
            LinearLayout col = new LinearLayout(this);
            col.setOrientation(LinearLayout.VERTICAL);
            TextView nome = panelText(r.nome + (FINAL_PRODUCTS.contains(r.id) ? "  🏷 final" : "")
                    + "  ·  compra " + fmt$(r.precoCompra) + " · venda " + fmt$(r.precoVenda), 14, Color.WHITE);
            TextView stk = panelText("Estoque: " + getStock(r.id), 14, 0xFF8FE38F);
            col.addView(nome);
            col.addView(stk);
            LinearLayout sellRow = panelRow();
            for (int q : new int[]{1, 10}) {
                final int sq = q;
                Button sell = smallButton("Vender ×" + sq);
                sell.setBackgroundResource(R.drawable.bg_button_green);
                sell.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) { sellResource(r.id, sq); }
                });
                sellRow.addView(sell);
            }
            col.addView(sellRow);
            marketStockViews.put(r.id, stk);
            row.addView(col, new LinearLayout.LayoutParams(0, -2, 1f));
            final int[] qtys = {1, 10, 100};
            for (int q : qtys) {
                final int qty = q;
                Button b = smallButton("×" + qty);
                b.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) { buyResource(r.id, qty); }
                });
                row.addView(b);
            }
            if (autoOk && !GameData.ehProdutoFinal(r.id)) {
                final Button auto = smallButton(compraAuto.contains(r.id) ? "Auto ✓" : "Auto");
                auto.setBackgroundResource(compraAuto.contains(r.id) ? R.drawable.bg_button_gold : R.drawable.bg_button_dark);
                auto.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        if (compraAuto.contains(r.id)) compraAuto.remove(r.id); else compraAuto.add(r.id);
                        save(); showMarket(); // reconstrói p/ refletir o toggle
                    }
                });
                row.addView(auto);
            }
            panelBody.addView(row);
        }
    }

    void showTeam() {
        openPanel("👥 Equipe");
        double sal = GameData.salarioTotalPorSegundo(funcionarios);
        double mult = GameData.multiplicadorEficienciaFuncionarios(funcsPerMachine(), pesquisas);
        panelBody.addView(panelText("Funcionários: " + funcionarios + " / " + GameData.MAX_FUNCIONARIOS, 16, Color.WHITE));
        panelBody.addView(panelText("Salário total: $" + String.format(java.util.Locale.US, "%.2f", sal) + "/s", 15, 0xFFFFD54A));
        panelBody.addView(panelText("Eficiência por máquina: ×" + String.format(java.util.Locale.US, "%.2f", mult)
                + " (" + funcsPerMachine() + " funcionário(s)/máquina)", 14, 0xFFBFE3FF));
        panelBody.addView(panelText("A eficiência é dividida igualmente entre as máquinas colocadas.", 13, 0xFF9FB6C9));
        LinearLayout row = panelRow();
        final int hireCost = GameData.custoContratacao(funcionarios + 1);
        Button hire = makeBigButton("Contratar\n" + fmt$(hireCost));
        styleEnabled(hire, funcionarios < GameData.MAX_FUNCIONARIOS && money >= hireCost, R.drawable.bg_button_green);
        hire.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (funcionarios >= GameData.MAX_FUNCIONARIOS) { toast("Equipe no máximo."); return; }
                if (money < hireCost) { toast("Saldo insuficiente."); return; }
                money -= hireCost; // contratação é investimento: fora do lucroLiquido e do $/s operacional
                funcionarios++; save(); updateMoney(); showTeam();
                setStatus("Funcionário contratado. Salário total $" + String.format(java.util.Locale.US, "%.2f", GameData.salarioTotalPorSegundo(funcionarios)) + "/s.");
            }
        });
        row.addView(hire);
        Button fire = makeBigButton("Demitir\n(grátis)");
        styleEnabled(fire, funcionarios > 0, R.drawable.bg_button_red);
        fire.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (funcionarios <= 0) return;
                funcionarios--; save(); showTeam();
                setStatus("Funcionário demitido (sem custo). Missão de contratar conta funcionários atuais.");
            }
        });
        row.addView(fire);
        panelBody.addView(row);
        if (funcionarios >= GameData.MAX_FUNCIONARIOS)
            panelBody.addView(panelText("Equipe no máximo.", 13, 0xFFFFB300));
        else if (money < hireCost)
            panelBody.addView(panelText("Sem saldo para contratar (" + fmt$(hireCost) + ").", 13, 0xFFF44336));
    }

    void showResearch() {
        openPanel("🔬 Pesquisas");
        panelBody.addView(panelText("Saldo: " + fmtMoney() + "   •   Compradas: " + pesquisas.size(), 15, 0xFFFFD54A));
        for (final GameData.Pesquisa p : GameData.PESQUISAS) {
            LinearLayout col = new LinearLayout(this);
            col.setOrientation(LinearLayout.VERTICAL);
            col.setPadding(0, dp(4), 0, dp(8));
            boolean ownedP = pesquisas.contains(p.id);
            List<String> missing = new ArrayList<String>();
            for (String pre : p.preRequisitos)
                if (!pesquisas.contains(pre)) {
                    GameData.Pesquisa pp = GameData.pesquisaPorId(pre);
                    missing.add(pp != null ? pp.nome : pre);
                }
            String head = p.nome + "  ·  " + fmt$(p.custo) + (ownedP ? "  ✓ comprada" : "");
            col.addView(panelText(head, 15, ownedP ? 0xFF8FE38F : Color.WHITE));
            col.addView(panelText(p.descricao, 13, 0xFFBFE3FF));
            if (!ownedP) {
                if (!missing.isEmpty()) {
                    StringBuilder sb = new StringBuilder("Falta: ");
                    for (int i = 0; i < missing.size(); i++) { if (i > 0) sb.append(", "); sb.append(missing.get(i)); }
                    col.addView(panelText(sb.toString(), 13, 0xFFF44336));
                }
                Button buy = makeBigButton("Comprar " + fmt$(p.custo));
                styleEnabled(buy, missing.isEmpty() && money >= p.custo, R.drawable.bg_button_blue);
                buy.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        if (pesquisas.contains(p.id)) return;
                        if (money < p.custo) { toast("Saldo insuficiente."); return; }
                        money -= p.custo; // pesquisa é investimento: fora do lucroLiquido/$/s
                        pesquisas.add(p.id);
                        save(); updateMoney(); rebuildCatalogButtons(); showResearch();
                        toast(p.nome + " pesquisada!");
                    }
                });
                col.addView(buy);
                if (missing.isEmpty() && money < p.custo)
                    col.addView(panelText("Sem saldo.", 13, 0xFFF44336));
            }
            panelBody.addView(col);
        }
    }

    void showMissions() {
        openPanel("🏆 Missões");
        for (final GameData.Missao ms : GameData.MISSOES) {
            LinearLayout col = new LinearLayout(this);
            col.setOrientation(LinearLayout.VERTICAL);
            col.setPadding(0, dp(4), 0, dp(8));
            boolean done = missoesResgatadas.contains(ms.id);
            boolean completa = !done && missaoCompleta(ms);
            col.addView(panelText(ms.nome + "  ·  +" + fmt$(ms.recompensaDinheiro), 15,
                    done ? 0xFF8FE38F : (completa ? 0xFFFFD54A : Color.WHITE)));
            col.addView(panelText(ms.descricao, 13, 0xFFBFE3FF));
            col.addView(panelText("Progresso: " + missaoProgressoTexto(ms), 13, 0xFF9FB6C9));
            if (done) {
                col.addView(panelText("✓ Resgatada", 14, 0xFF8FE38F));
            } else if (completa) {
                Button claim = makeBigButton("Resgatar " + fmt$(ms.recompensaDinheiro));
                claim.setBackgroundResource(R.drawable.bg_button_gold);
                claim.setTextColor(0xFF14202B);
                claim.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        if (missoesResgatadas.contains(ms.id) || !missaoCompleta(ms)) {
                            toast("Missão não resgatável agora."); showMissions(); return; // guard claim-once
                        }
                        money += ms.recompensaDinheiro; // recompensa não é receita/lucro
                        missoesResgatadas.add(ms.id);     // claim-once: nunca resgatável de novo
                        save(); updateMoney(); showMissions();
                        toast("Missão \"" + ms.nome + "\" resgatada!");
                    }
                });
                col.addView(claim);
            }
            panelBody.addView(col);
        }
    }

    void showSettings() {
        openPanel("⚙ Configurações");
        String vn;
        try { vn = getPackageManager().getPackageInfo(getPackageName(), 0).versionName; }
        catch (Exception e) { vn = "2.2"; }
        panelBody.addView(panelText("Factory Tycoon v" + vn, 17, Color.WHITE));
        panelBody.addView(panelText("Como jogar:\n"
                + "1) Compre matéria-prima no Mercado (toque no saldo/HUD).\n"
                + "2) Construa máquinas em parcelas suas e veja produzir (barra verde; OCIOSA = sem insumo).\n"
                + "3) Produtos finais são vendidos automaticamente a cada tick; intermediários podem ser vendidos à mão.\n"
                + "4) Pesquise para desbloquear máquinas, contrate equipe para acelerar e melhore máquinas no card (toque em Câmera).\n"
                + "5) Esteiras adjacentes aceleram máquinas vizinhas (+10% cada, máx. +20%).\n"
                + "6) Expanda o terreno no modo Terreno e complete missões no painel 🏆.", 14, 0xFFBFE3FF));
        panelBody.addView(panelText("Sem produção/salário offline: produção e salários só avançam com o app aberto.", 14, 0xFFFFD54A));

        Button recenter = makeBigButton("🎯 Recentralizar câmera");
        recenter.setBackgroundResource(R.drawable.bg_button_blue);
        recenter.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                gameView.recenter();
                closePanel();
                setStatus("Câmera recentralizada.");
            }
        });
        panelBody.addView(recenter);

        Button wipe = makeBigButton("🗑 Apagar progresso");
        wipe.setBackgroundResource(R.drawable.bg_button_red);
        wipe.setTextColor(0xFFFF8A80);
        wipe.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                new AlertDialog.Builder(MainActivity.this)
                        .setTitle("Apagar progresso?")
                        .setMessage("Isto apaga dinheiro, máquinas, estoque, pesquisas, equipe e missões. Não dá para desfazer.")
                        .setPositiveButton("Apagar", new android.content.DialogInterface.OnClickListener() {
                            @Override public void onClick(android.content.DialogInterface d, int w) {
                                new AlertDialog.Builder(MainActivity.this)
                                        .setTitle("Tem certeza absoluta?")
                                        .setMessage("Segunda confirmação: apagar TUDO e recomeçar do zero com $1.000?")
                                        .setPositiveButton("Apagar tudo", new android.content.DialogInterface.OnClickListener() {
                                            @Override public void onClick(android.content.DialogInterface d2, int w2) {
                                                resetProgress();
                                            }
                                        })
                                        .setNegativeButton("Cancelar", null)
                                        .show();
                            }
                        })
                        .setNegativeButton("Cancelar", null)
                        .show();
            }
        });
        panelBody.addView(wipe);
    }

    void resetProgress() {
        prefs.edit().clear().apply(); // apaga o save inteiro, sem reinstalar
        saveBloqueado = false;
        money = DINHEIRO_INICIAL;
        machines.clear();
        estoque.clear(); produzido.clear();
        pesquisas.clear(); missoesResgatadas.clear(); compraAuto.clear();
        funcionarios = 0; lucroLiquido = 0; salarioRestante = 0; tempoJogo = 0;
        cashEvents.clear(); selected = null; cardMachine = null;
        owned = new boolean[WORLD][WORLD];
        for (int x = GameData.PARCELA_INICIAL_X; x < GameData.PARCELA_INICIAL_X + GameData.PARCELA_INICIAL_LADO; x++)
            for (int y = GameData.PARCELA_INICIAL_Y; y < GameData.PARCELA_INICIAL_Y + GameData.PARCELA_INICIAL_LADO; y++)
                if (inWorld(x, y)) owned[x][y] = true;
        buildType = null;
        rebuildCatalogButtons();
        save(); // grava estado inicial limpo (v3)
        closePanel(); updateMoney(); gameView.invalidate();
        setStatus("Progresso apagado — recomeçando com $1.000.");
        toast("Progresso apagado.");
    }

    String machineStateText(Machine m) {
        if (isBelt(m)) return "Esteira · direção " + (m.rot * 90) + "°";
        GameData.Maquina def = GameData.maquinaPorId(m.typeId);
        if (def == null) return "Estado: desconhecida";
        if (!m.emCiclo) return "Estado: ociosa (sem insumos)";
        double ciclo = cicloEfetivo(m);
        int pct = (int) Math.min(100, Math.max(0, m.progresso / ciclo * 100.0));
        return "Estado: produzindo " + pct + "%";
    }

    void showMachineCard(final Machine m) {
        openPanel("🔧 " + machineName(m));
        panelTitle.setTextColor(0xFFFFD54A);
        panelTitle.setTextSize(20);
        cardMachine = m;
        GameData.Maquina def = GameData.maquinaPorId(m.typeId);
        cardInfoView = panelText("Nível " + m.nivel + "  ·  " + machineStateText(m), 16, Color.WHITE);
        panelBody.addView(cardInfoView);
        if (def != null) {
            StringBuilder io = new StringBuilder("Entrada: ");
            io.append(def.entradaQtd).append(" ").append(recursoNome(def.entradaId));
            if (def.entrada2Id != null) io.append(" + ").append(def.entrada2Qtd).append(" ").append(recursoNome(def.entrada2Id));
            io.append("  →  Saída: ").append(def.saidaQtd).append(" ").append(recursoNome(def.saidaId));
            panelBody.addView(panelText(io.toString(), 14, 0xFFBFE3FF));
            double ciclo = cicloEfetivo(m);
            double eff = GameData.eficienciaMaquina(def.id, m.nivel, funcsPerMachine(), pesquisas);
            panelBody.addView(panelText("Ciclo: " + String.format(java.util.Locale.US, "%.1f", ciclo > 0 ? ciclo : def.tempoCicloSegundos)
                    + "s  ·  Eficiência ×" + String.format(java.util.Locale.US, "%.2f", eff), 14, 0xFFBFE3FF));
            int adj = esteirasAdjacentes(m);
            double bonusPct = GameData.bonusEsteiras(adj) * 100.0;
            panelBody.addView(panelText("Esteiras adjacentes: " + adj + " (+" + String.format(java.util.Locale.US, "%.0f", bonusPct) + "% velocidade)", 14, 0xFFFFD54A));
        }
        panelBody.addView(panelText("Em (" + m.x + "," + m.y + ")  ·  " + (m.rot * 90) + "°  ·  Reembolso ao demolir: "
                + fmt$(m.custoPago / 2), 14, 0xFF9FB6C9));

        if (isBelt(m)) panelBody.addView(panelText("Esteira dá +10% de velocidade a cada máquina adjacente (máx. +20%).", 13, 0xFFBFE3FF));
        LinearLayout row1 = panelRow();
        final int upCost = GameData.custoMelhoria(m.typeId, m.nivel);
        Button upgrade = makeBigButton(GameData.podeMelhorar(m.nivel) ? "Melhorar\n" + fmt$(upCost) : "Nível máximo");
        if (isBelt(m)) upgrade.setVisibility(View.GONE); // esteira não tem nível
        styleEnabled(upgrade, GameData.podeMelhorar(m.nivel) && money >= upCost, R.drawable.bg_button_gold);
        if (GameData.podeMelhorar(m.nivel) && money >= upCost) upgrade.setTextColor(0xFF14202B);
        upgrade.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (!GameData.podeMelhorar(m.nivel)) { toast("Nível máximo (" + GameData.MAX_NIVEL_MAQUINA + ")."); return; }
                int c = GameData.custoMelhoria(m.typeId, m.nivel);
                if (c < 0) { toast("Não pode melhorar."); return; }
                if (money < c) { toast("Saldo insuficiente para melhorar (" + fmt$(c) + ")."); return; }
                money -= c; // melhoria é investimento: fora do lucroLiquido/$/s
                m.custoPago += c; m.nivel++;
                save(); updateMoney(); showMachineCard(m);
                toast(machineName(m) + " agora é nível " + m.nivel + ".");
            }
        });
        row1.addView(upgrade);
        Button move = makeBigButton("✋ Mover");
        move.setBackgroundResource(R.drawable.bg_button_blue);
        move.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                closePanel();
                mode = MODE_MOVE; selected = m;
                setStatus(machineName(m) + " selecionada — toque no destino.");
                refreshButtons(); gameView.invalidate();
            }
        });
        row1.addView(move);
        panelBody.addView(row1);

        LinearLayout row2 = panelRow();
        Button rotate = makeBigButton("🔄 Girar");
        rotate.setBackgroundResource(R.drawable.bg_button_blue);
        rotate.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                m.rot = (m.rot + 1) & 3; save(); showMachineCard(m); gameView.invalidate();
            }
        });
        row2.addView(rotate);
        Button demolish = makeBigButton("💥 Demolir\n+" + fmt$(m.custoPago / 2));
        demolish.setBackgroundResource(R.drawable.bg_button_red);
        demolish.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                int refund = m.custoPago / 2;
                String nome = machineName(m);
                refundInputsIfRunning(m);
                machines.remove(m);
                if (selected == m) selected = null;
                money += refund; // reembolso não conta como lucro de vendas
                save(); updateMoney(); closePanel();
                setStatus(nome + " demolida. Reembolso " + fmt$(refund) + ".");
                gameView.clearHover(); gameView.invalidate();
            }
        });
        row2.addView(demolish);
        panelBody.addView(row2);
    }

    void updateMachineCard() {
        if (cardInfoView != null && cardMachine != null && panelRoot != null
                && panelRoot.getVisibility() == View.VISIBLE)
            cardInfoView.setText("Nível " + cardMachine.nivel + "  ·  " + machineStateText(cardMachine));
    }

    // ---------- ações por toque ----------
    void onCellTap(int x, int y) {
        if (!inWorld(x, y)) return;
        switch (mode) {
            case MODE_BUILD: {
                if (buildType == null) { toast("Catálogo vazio — pesquise para desbloquear máquinas."); return; }
                if (!owned[x][y]) { toast(isAdjacentToOwned(x, y) ? "Parcela bloqueada — use Terreno para comprar." : "Fora das suas parcelas."); return; }
                if (machineAt(x, y) != null) { toast("Célula ocupada."); return; }
                if (money < buildType.cost()) { toast("Dinheiro insuficiente para " + buildType.name() + " (" + fmt$(buildType.cost()) + ")."); return; }
                money -= buildType.cost(); // construção é investimento: fora do lucroLiquido/$/s
                machines.add(new Machine(buildType.id(), x, y, 0, buildType.cost(), 1));
                popAnims.put(buildType.id() + "@" + x + "," + y, System.currentTimeMillis());
                selected = null; save(); updateMoney();
                setStatus(buildType.name() + " construída em (" + x + "," + y + "). Toque outra parcela ou Mover/Girar.");
                gameView.clearHover(); gameView.invalidate();
                break;
            }
            case MODE_MOVE: {
                Machine at = machineAt(x, y);
                if (selected == null) {
                    if (at == null) { toast("Toque numa máquina para mover."); return; }
                    selected = at;
                    setStatus(machineName(at) + " selecionada — toque no destino.");
                } else if (at == selected) {
                    selected = null; setStatus("Movimento cancelado.");
                } else if (!owned[x][y]) {
                    toast("Destino fora das suas parcelas.");
                } else if (at != null) {
                    toast("Destino ocupado.");
                } else {
                    selected.x = x; selected.y = y; selected = null;
                    save(); setStatus("Máquina movida.");
                    gameView.clearHover();
                }
                gameView.invalidate();
                break;
            }
            case MODE_ROTATE: {
                Machine at = machineAt(x, y);
                if (at == null) at = selected;
                if (at == null) { toast("Toque numa máquina para girar."); return; }
                selected = at;
                at.rot = (at.rot + 1) & 3; save();
                setStatus(machineName(at) + " girada para " + (at.rot * 90) + "°.");
                gameView.invalidate();
                break;
            }
            case MODE_DEMOLISH: {
                Machine at = machineAt(x, y);
                if (at == null) at = selected;
                if (at == null) { toast("Toque numa máquina para demolir."); return; }
                int refund = at.custoPago / 2;
                String nome = machineName(at);
                refundInputsIfRunning(at);
                machines.remove(at); if (selected == at) selected = null;
                if (cardMachine == at) closePanel();
                money += refund; save(); updateMoney();
                setStatus(nome + " demolida. Reembolso " + fmt$(refund) + " (50% do pago).");
                gameView.clearHover(); gameView.invalidate();
                break;
            }
            case MODE_LAND: {
                if (owned[x][y]) { setStatus("Parcela (" + x + "," + y + ") já é sua."); return; }
                if (!isAdjacentToOwned(x, y)) { toast("Só dá para comprar parcela vizinha às suas."); return; }
                final int cx = x, cy = y, cost = landCost(x, y);
                if (money < cost) { toast("Precisa de " + fmt$(cost) + " para esta parcela."); return; }
                new AlertDialog.Builder(this)
                        .setTitle("Comprar parcela")
                        .setMessage("Parcela (" + cx + "," + cy + ") por " + fmt$(cost) + "? Saldo: " + fmtMoney() + ".")
                        .setPositiveButton("Comprar", new android.content.DialogInterface.OnClickListener() {
                            @Override public void onClick(android.content.DialogInterface d, int w) {
                                if (money < cost) { toast("Dinheiro insuficiente."); return; }
                                money -= cost; // terreno é investimento: fora do lucroLiquido/$/s
                                owned[cx][cy] = true;
                                ringAnims.put(cx + "," + cy, System.currentTimeMillis());
                                save(); updateMoney();
                                setStatus("Parcela (" + cx + "," + cy + ") comprada! Agora pode construir nela.");
                                gameView.invalidate();
                            }
                        })
                        .setNegativeButton("Cancelar", null)
                        .show();
                break;
            }
            default: { // câmera/inspecionar: tocar máquina abre o card
                Machine at = machineAt(x, y);
                if (at != null) {
                    selected = at;
                    showMachineCard(at);
                } else {
                    setStatus("Parcela (" + x + "," + y + "): " + (owned[x][y] ? "sua, livre." : "bloqueada (" + fmt$(landCost(x, y)) + ")."));
                }
                gameView.invalidate();
            }
        }
    }

    // ================= VIEW ISOMÉTRICA =================
    class GameView extends View {
        static final float BASE_TW = 84f, BASE_TH = 42f;
        float originX, originY, zoom = 1f;
        boolean centered = false;
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        int hoverX = -1, hoverY = -1;
        float downX, downY, lastX, lastY;
        boolean moved;
        ScaleGestureDetector scaleDet;
        int activePointer = -1;
        LinearGradient bgGradient = null;              // criado 1x por tamanho (onSizeChanged)
        DashPathEffect[] dashPhases = null;            // marching ants pré-fabricados
        DashPathEffect hazardDash = null;

        GameView(MainActivity ctx) {
            super(ctx);
            setBackgroundColor(0xFF2F3E4D);
            scaleDet = new ScaleGestureDetector(ctx, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
                @Override public boolean onScale(ScaleGestureDetector d) {
                    float f = d.getScaleFactor();
                    if (Math.abs(f - 1f) > 0.001f) zoomAround(d.getFocusX(), d.getFocusY(), f);
                    return true;
                }
            });
        }

        float tw() { return BASE_TW * zoom; }
        float th() { return BASE_TH * zoom; }
        float sx(int gx, int gy) { return originX + (gx - gy) * tw() / 2f; }
        float sy(int gx, int gy) { return originY + (gx + gy) * th() / 2f; }

        boolean isFinite(float f) { return !Float.isNaN(f) && !Float.isInfinite(f); }

        /** Limita a origem: o centro do bloco (grade 6,6) fica a no máximo 1 tela fora do canvas. */
        void clampOrigin() {
            int w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            if (originX < -w) originX = -w;
            if (originX > 2f * w) originX = 2f * w;
            float lo = -h - 6f * th(), hi = 2f * h - 6f * th();
            if (originY < lo) originY = lo;
            if (originY > hi) originY = hi;
        }

        /** Guarda da câmera: zoom/origem inválidos ou mundo fora de alcance -> recentraliza. */
        void validateCamera() {
            if (!isFinite(zoom) || !isFinite(originX) || !isFinite(originY) || zoom <= 0f) {
                zoom = 1f; originX = getWidth() / 2f; originY = getHeight() / 2f;
            }
            int w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            float bcx = originX, bcy = originY + 6f * th(); // tela do centro do bloco inicial
            if (bcx < -w || bcx > 2f * w || bcy < -h || bcy > 2f * h) recenter();
            else clampOrigin();
        }

        void zoomAround(float fx, float fy, float factor) {
            if (!isFinite(factor) || !isFinite(zoom) || zoom <= 0f) return;
            float nz = Math.max(0.4f, Math.min(2.6f, zoom * factor));
            if (!isFinite(nz) || nz <= 0f) return;
            float r = nz / zoom; zoom = nz;
            originX = fx - (fx - originX) * r;
            originY = fy - (fy - originY) * r;
            if (!isFinite(originX) || !isFinite(originY)) { recenter(); return; }
            clampOrigin();
            invalidate();
        }
        void zoomBy(float f) { zoomAround(getWidth() / 2f, getHeight() / 2f, f); }

        /** Pan de um tile na direção iso (dx,dy) — usado pelo teclado. */
        void panTiles(int dx, int dy) {
            originX -= (dx - dy) * tw() / 2f;
            originY -= (dx + dy) * th() / 2f;
            clampOrigin();
            invalidate();
        }

        /** Célula (float) sob um pixel, usando origem/zoom atuais. */
        float[] screenToCellFloat(float px, float py) {
            float ix = (px - originX) / (tw() / 2f);
            float iy = (py - originY) / (th() / 2f);
            return new float[]{(ix + iy) / 2f, (iy - ix) / 2f};
        }

        /** Zoom inicial: retrato ~5,75 tiles visíveis (tiles ~180px); paisagem pelo menor lado. */
        float initialZoom(int w, int h) {
            float z = h >= w ? w / (5.75f * BASE_TW) : Math.min(w, h) / (5.5f * BASE_TW);
            return Math.max(1.2f, Math.min(2.6f, z));
        }

        /** Volta ao enquadramento inicial (mesma regra do onSizeChanged). */
        void recenter() {
            int w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            zoom = initialZoom(w, h);
            originX = w / 2f;
            originY = h / 2f - 6f * th();
            if (!isFinite(zoom) || !isFinite(originX) || !isFinite(originY)) { zoom = 1f; originX = w / 2f; originY = h / 2f; }
            invalidate();
        }

        int[] screenToCell(float px, float py) {
            float ix = (px - originX) / (tw() / 2f);
            float iy = (py - originY) / (th() / 2f);
            int x = (int) Math.floor((ix + iy) / 2f);
            int y = (int) Math.floor((iy - ix) / 2f);
            return new int[]{x, y};
        }

        @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
            super.onSizeChanged(w, h, ow, oh);
            if (w <= 0 || h <= 0) return;
            bgGradient = new LinearGradient(0, 0, 0, h, 0xFFBFE3F2, 0xFF7FB2CC, Shader.TileMode.CLAMP);
            if (dashPhases == null) {
                dashPhases = new DashPathEffect[8];
                for (int i = 0; i < 8; i++)
                    dashPhases[i] = new DashPathEffect(new float[]{16f, 11f}, -i * 3.4f);
                hazardDash = new DashPathEffect(new float[]{14f, 14f}, 0f);
            }
            if (!centered) {
                // Zoom inicial pelo bloco possuído (bordas do mapa podem cortar; pan/zoom-out resolve).
                zoom = initialZoom(w, h);
                // Centro do bloco inicial (grade 6,6) no centro do canvas: 4x4 visível sem pan.
                originX = w / 2f;
                originY = h / 2f - 6f * th();
                centered = true;
            } else if (ow > 0 && oh > 0 && (ow != w || oh != h)) {
                float ratio = Math.max(Math.max(w / (float) ow, ow / (float) w),
                                       Math.max(h / (float) oh, oh / (float) h));
                if (!isFinite(zoom) || !isFinite(originX) || !isFinite(originY) || zoom <= 0f || ratio > 2.5f) {
                    // Mudança brusca de display/tamanho (ex.: troca de tela virtual): reenquadra do zero.
                    zoom = initialZoom(w, h);
                    originX = w / 2f;
                    originY = h / 2f - 6f * th();
                } else {
                    // Preserva o ponto do mundo no centro usando a geometria ANTIGA (origem/zoom atuais).
                    float[] cell = screenToCellFloat(ow / 2f, oh / 2f);
                    originX = w / 2f - (cell[0] - cell[1]) * tw() / 2f;
                    originY = h / 2f - (cell[0] + cell[1]) * th() / 2f;
                    clampOrigin();
                }
            }
            Log.d("FactoryTycoon", "onSizeChanged w=" + w + " h=" + h + " ow=" + ow + " oh=" + oh
                    + " zoom=" + zoom + " origin=" + originX + "," + originY + " centered=" + centered);
        }

        Path diamond(int x, int y, float inset, float lift) {
            float topX = sx(x, y) + tw() / 2f, topY = sy(x, y) - lift;
            float rightX = sx(x + 1, y) - inset, rightY = sy(x + 1, y) - lift;
            float botX = sx(x + 1, y + 1) - tw() / 2f + inset, botY = sy(x + 1, y + 1) - lift;
            float leftX = sx(x, y + 1) + inset, leftY = sy(x, y + 1) - lift;
            float ccx = (topX + botX) / 2f, ccy = (topY + botY) / 2f;
            Path p = new Path();
            p.moveTo(ccx + (topX - ccx) * (1f - inset / (tw() / 2f)), ccy + (topY - ccy) * (1f - inset / (th() / 2f)));
            p.lineTo(ccx + (rightX - ccx) * (1f - inset / (tw() / 2f)), ccy + (rightY - ccy) * (1f - inset / (th() / 2f)));
            p.lineTo(ccx + (botX - ccx) * (1f - inset / (tw() / 2f)), ccy + (botY - ccy) * (1f - inset / (th() / 2f)));
            p.lineTo(ccx + (leftX - ccx) * (1f - inset / (tw() / 2f)), ccy + (leftY - ccy) * (1f - inset / (th() / 2f)));
            p.close();
            return p;
        }

        void diamondFill(Canvas c, int x, int y, float inset, float lift, int color) {
            paint.setStyle(Paint.Style.FILL); paint.setColor(color);
            c.drawPath(diamond(x, y, inset, lift), paint);
        }
        void diamondStroke(Canvas c, int x, int y, float inset, float lift, int color, float w) {
            paint.setStyle(Paint.Style.STROKE); paint.setColor(color); paint.setStrokeWidth(w);
            c.drawPath(diamond(x, y, inset, lift), paint);
        }

        void drawLock(Canvas c, float cx, float cy, float s) {
            paint.setStyle(Paint.Style.FILL); paint.setColor(0xFFD8DEE6);
            c.drawRoundRect(cx - s * 0.5f, cy - s * 0.1f, cx + s * 0.5f, cy + s * 0.7f, 2, 2, paint);
            paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(Math.max(1.5f, s * 0.16f));
            c.drawArc(cx - s * 0.32f, cy - s * 0.85f, cx + s * 0.32f, cy + s * 0.25f, 180, 180, false, paint);
            paint.setStyle(Paint.Style.FILL); paint.setColor(0xFF3A4654);
            c.drawCircle(cx, cy + s * 0.28f, Math.max(1.5f, s * 0.13f), paint);
        }

        void drawHazardLine(Canvas c, float x1, float y1, float x2, float y2, float w, int seg) {
            paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(w); paint.setStrokeCap(Paint.Cap.BUTT);
            for (int i = 0; i < seg; i++) {
                float f0 = (float) i / seg, f1 = f0 + 1f / seg;
                paint.setColor((i & 1) == 0 ? 0xFFFFC733 : 0xFF232830);
                c.drawLine(x1 + (x2 - x1) * f0, y1 + (y2 - y1) * f0, x1 + (x2 - x1) * f1, y1 + (y2 - y1) * f1, paint);
            }
        }

        /** Caixa de madeira isométrica simples centrada em (cx,cy), meia-largura s. */
        void drawCrateAt(Canvas c, float cx, float cy, float s) {
            float hgt = s * 0.85f;
            Path top = new Path();
            top.moveTo(cx, cy - s * 0.5f); top.lineTo(cx + s, cy); top.lineTo(cx, cy + s * 0.5f); top.lineTo(cx - s, cy); top.close();
            paint.setStyle(Paint.Style.FILL);
            Path lf = new Path(); lf.moveTo(cx - s, cy); lf.lineTo(cx, cy + s * 0.5f); lf.lineTo(cx, cy + s * 0.5f + hgt); lf.lineTo(cx - s, cy + hgt); lf.close();
            paint.setColor(0xFF8A5A2E); c.drawPath(lf, paint);
            Path rf = new Path(); rf.moveTo(cx + s, cy); rf.lineTo(cx, cy + s * 0.5f); rf.lineTo(cx, cy + s * 0.5f + hgt); rf.lineTo(cx + s, cy + hgt); rf.close();
            paint.setColor(0xFFA66A35); c.drawPath(rf, paint);
            paint.setColor(0xFFC08A4E); c.drawPath(top, paint);
            paint.setStyle(Paint.Style.STROKE); paint.setColor(0xFF3E2A12); paint.setStrokeWidth(Math.max(1.2f, 1.6f * zoom));
            c.drawPath(top, paint); c.drawPath(lf, paint); c.drawPath(rf, paint);
            paint.setColor(0xFF6E4522);
            c.drawLine(cx - s, cy + hgt * 0.5f, cx, cy + s * 0.5f + hgt * 0.5f, paint);
            c.drawLine(cx + s, cy + hgt * 0.5f, cx, cy + s * 0.5f + hgt * 0.5f, paint);
        }

        /** Base de grama sob o mapa + caminho de terra ao longo da borda sul. */
        void drawGrassBase(Canvas c) {
            float tw2 = tw(), th2 = th();
            float Tx = sx(-2, -2) + tw2 / 2f, Ty = sy(-2, -2);
            float Rx = sx(14, -2), Ry = sy(14, -2);
            float Bx = sx(14, 14) - tw2 / 2f, By = sy(14, 14);
            float Lx = sx(-2, 14), Ly = sy(-2, 14);
            Path area = new Path();
            area.moveTo(Tx, Ty); area.lineTo(Rx, Ry); area.lineTo(Bx, By); area.lineTo(Lx, Ly); area.close();
            paint.setStyle(Paint.Style.FILL); paint.setColor(0xFF79B657);
            c.drawPath(area, paint);
            // manchas determinísticas esparsas na grama externa
            paint.setColor(0xFF8CC46A);
            for (int i = 0; i < 26; i++) {
                float gx = -1.5f + (i * 37 % 15), gy = -1.5f + (i * 53 % 15);
                if (gx >= 0 && gx < 12 && gy >= 0 && gy < 12) continue;
                float px = sx((int) gx, (int) gy) + tw2 / 2f + (i * 29 % 40) - 20;
                float py = sy((int) gx, (int) gy) + th2 / 2f + (i * 41 % 20) - 10;
                c.drawOval(px - tw2 * 0.3f, py - th2 * 0.18f, px + tw2 * 0.3f, py + th2 * 0.18f, paint);
            }
            // caminho de terra batida ao longo da borda sul (fora dos tiles)
            float wRx = sx(12, 0), wRy = sy(12, 0);
            float wBx = sx(12, 12) - tw2 / 2f, wBy = sy(12, 12);
            float wLx = sx(0, 12), wLy = sy(0, 12);
            float offY = th2 * 0.55f;
            paint.setStyle(Paint.Style.STROKE); paint.setStrokeCap(Paint.Cap.ROUND); paint.setStrokeJoin(Paint.Join.ROUND);
            paint.setColor(0xFFC2A06B); paint.setStrokeWidth(Math.max(6f, th2 * 0.85f));
            Path dirt = new Path();
            dirt.moveTo(wRx, wRy + offY); dirt.lineTo(wBx, wBy + offY); dirt.lineTo(wLx, wLy + offY);
            c.drawPath(dirt, paint);
            paint.setColor(0xFFB08D57); paint.setStrokeWidth(Math.max(3f, th2 * 0.4f));
            c.drawPath(dirt, paint);
        }

        boolean nearOwned(int x, int y, int r) {
            for (int i = x - r; i <= x + r; i++) for (int j = y - r; j <= y + r; j++)
                if (inWorld(i, j) && owned[i][j]) return true;
            return false;
        }

        /** Saia lateral 3D + linha amarela pintada numa aresta do tile. */
        void drawPlatformEdge(Canvas c, float x1, float y1, float x2, float y2, float cx, float cy, boolean skirt) {
            float skirtH = th() * 0.34f;
            if (skirt) {
                Path quad = new Path();
                quad.moveTo(x1, y1); quad.lineTo(x2, y2);
                quad.lineTo(x2, y2 + skirtH); quad.lineTo(x1, y1 + skirtH); quad.close();
                paint.setStyle(Paint.Style.FILL); paint.setColor(0xFF8E959D);
                c.drawPath(quad, paint);
                paint.setStyle(Paint.Style.STROKE); paint.setColor(0xFF5C646D); paint.setStrokeWidth(Math.max(1f, 1.3f * zoom));
                c.drawPath(quad, paint);
            }
            // linha amarela fina, recuada para dentro do tile
            float inX = (cx - (x1 + x2) / 2f), inY = (cy - (y1 + y2) / 2f);
            float il = (float) Math.hypot(inX, inY);
            if (il > 0) { inX = inX / il * th() * 0.22f; inY = inY / il * th() * 0.22f; }
            paint.setStyle(Paint.Style.STROKE); paint.setColor(0xFFE8C33A);
            paint.setStrokeWidth(Math.max(1.5f, 2f * zoom)); paint.setStrokeCap(Paint.Cap.BUTT);
            c.drawLine(x1 + inX, y1 + inY, x2 + inX, y2 + inY, paint);
        }

        void drawTile(Canvas c, int x, int y) {
            boolean own = owned[x][y];
            boolean adj = !own && isAdjacentToOwned(x, y);
            float Tx = sx(x, y) + tw() / 2f, Ty = sy(x, y);
            float Rx = sx(x + 1, y), Ry = sy(x + 1, y);
            float Bx = sx(x + 1, y + 1) - tw() / 2f, By = sy(x + 1, y + 1);
            float Lx = sx(x, y + 1), Ly = sy(x, y + 1);
            float cx = (Tx + Bx) / 2f, cy = (Ty + By) / 2f;
            int col = own ? (((x + y) & 1) == 0 ? 0xFFC9CDD2 : 0xFFBFC5CC) : 0xFF79B657;

            if (own) {
                // saia 3D só nas arestas frontais voltadas ao não-possuído (silhueta visível)
                boolean eR = !inWorld(x + 1, y) || !owned[x + 1][y];
                boolean eB = !inWorld(x, y + 1) || !owned[x][y + 1];
                if (eR) drawPlatformEdge(c, Rx, Ry, Bx, By, cx, cy, true);
                if (eB) drawPlatformEdge(c, Lx, Ly, Bx, By, cx, cy, true);
            }
            diamondFill(c, x, y, 1f, 0, col);
            if (own) {
                diamondStroke(c, x, y, 1.5f, 0, 0xFF79828C, 1.3f);
                // linha amarela pintada SÓ no perímetro frontal real (eR/eB), nunca no meio
                boolean eR = !inWorld(x + 1, y) || !owned[x + 1][y];
                boolean eB = !inWorld(x, y + 1) || !owned[x][y + 1];
                if (eR) drawPlatformEdge(c, Rx, Ry, Bx, By, cx, cy, false);
                if (eB) drawPlatformEdge(c, Lx, Ly, Bx, By, cx, cy, false);
                // juntas finas e claras de dilatação
                paint.setStyle(Paint.Style.STROKE); paint.setColor(0xFFB9C0C7); paint.setStrokeWidth(Math.max(0.8f, 0.9f * zoom));
                c.drawLine((Tx + Rx) / 2, (Ty + Ry) / 2, (Lx + Bx) / 2, (Ly + By) / 2, paint);
                c.drawLine((Tx + Lx) / 2, (Ty + Ly) / 2, (Rx + Bx) / 2, (Ry + By) / 2, paint);
            } else {
                // grama contínua: overlay translúcido sutil por tile, sem stroke (sem tabuleiro)
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(Color.argb(11, ((x + y) & 1) == 0 ? 255 : 14, ((x + y) & 1) == 0 ? 255 : 66, ((x + y) & 1) == 0 ? 255 : 22));
                c.drawPath(diamond(x, y, 1f, 0), paint);
                // mancha suave determinística para quebrar o padrão
                int mh = (x * 41 + y * 67 + 7) % 100;
                if (mh < 26) {
                    float mx = cx + ((x * 29 + y * 13) % 21 - 10) * tw() * 0.012f;
                    float my = cy + ((x * 17 + y * 31) % 13 - 6) * th() * 0.02f;
                    paint.setColor(Color.argb(16, 24, 84, 30));
                    c.drawOval(mx - tw() * 0.22f, my - th() * 0.12f, mx + tw() * 0.22f, my + th() * 0.12f, paint);
                }
            }
            if (adj) {
                // marcadores de canto âmbar com pulso sutil (corner brackets)
                long now = System.currentTimeMillis();
                int alpha = (int) (165 + 75 * Math.sin(now / 420.0 + (x + y) * 0.7));
                paint.setStyle(Paint.Style.STROKE);
                paint.setColor(Color.argb(alpha, 255, 176, 32));
                paint.setStrokeWidth(Math.max(2f, 2.6f * zoom)); paint.setStrokeCap(Paint.Cap.ROUND);
                float arm = tw() * 0.2f, ins = tw() * 0.07f;
                float[][] corn = {{Tx, Ty}, {Rx, Ry}, {Bx, By}, {Lx, Ly}};
                float[][] dirA = {{0.5f, 0.25f}, {0.5f, -0.25f}, {-0.5f, -0.25f}, {-0.5f, 0.25f}};
                for (int k = 0; k < 4; k++) {
                    float kx = corn[k][0], ky = corn[k][1];
                    float mx = cx + (kx - cx) * 0.82f, my = cy + (ky - cy) * 0.82f; // recua ao centro
                    float dx1 = -dirA[k][1] * arm * 2f, dy1 = dirA[k][0] * arm; // ao longo de uma aresta
                    float dx2 = dirA[k][0] * arm * 2f * 0.5f, dy2 = -dirA[k][1] * arm * 2f * 0.5f;
                    c.drawLine(mx + ins * 0.2f, my, mx + dx1, my + dy1 * 0.5f, paint);
                    c.drawLine(mx, my, mx + dx2, my + dy2, paint);
                }
            } else {
                // bloqueado: decoração esparsa só longe das parcelas possuídas/compráveis
                if (!nearOwned(x, y, 2)) {
                    int h = (x * 31 + y * 57 + 13) % 100;
                    if (h < 10) {
                        // árvore low-poly: sombra + tronco + cone/esfera
                        paint.setStyle(Paint.Style.FILL); paint.setColor(Color.argb(70, 20, 50, 15));
                        c.drawOval(cx - tw() * 0.18f, cy + th() * 0.02f, cx + tw() * 0.18f, cy + th() * 0.22f, paint);
                        paint.setColor(0xFF7A4A21);
                        c.drawRect(cx - tw() * 0.03f, cy - th() * 0.28f, cx + tw() * 0.03f, cy + th() * 0.08f, paint);
                        paint.setColor(0xFF2E7D32);
                        Path cone = new Path();
                        cone.moveTo(cx, cy - th() * 1.05f); cone.lineTo(cx - tw() * 0.2f, cy - th() * 0.2f); cone.lineTo(cx + tw() * 0.2f, cy - th() * 0.2f); cone.close();
                        c.drawPath(cone, paint);
                        paint.setColor(0xFF43A047);
                        Path cone2 = new Path();
                        cone2.moveTo(cx, cy - th() * 1.3f); cone2.lineTo(cx - tw() * 0.13f, cy - th() * 0.55f); cone2.lineTo(cx + tw() * 0.13f, cy - th() * 0.55f); cone2.close();
                        c.drawPath(cone2, paint);
                    } else if (h < 17) {
                        paint.setStyle(Paint.Style.FILL); paint.setColor(0xFF8A9299);
                        c.drawOval(cx - tw() * 0.15f, cy - th() * 0.12f, cx + tw() * 0.09f, cy + th() * 0.14f, paint);
                        paint.setColor(0xFF6E777F);
                        c.drawOval(cx + tw() * 0.01f, cy - th() * 0.18f, cx + tw() * 0.2f, cy + th() * 0.05f, paint);
                    } else if (h < 23) {
                        paint.setStyle(Paint.Style.FILL); paint.setColor(0xFF43A047);
                        c.drawCircle(cx - tw() * 0.08f, cy - th() * 0.18f, th() * 0.3f, paint);
                        paint.setColor(0xFF2E7D32);
                        c.drawCircle(cx + tw() * 0.09f, cy - th() * 0.08f, th() * 0.22f, paint);
                    }
                }
            }
        }

        /** Linha de alerta discreta p/ tiles bloqueados (âmbar apagado, segmentos grossos). */
        void drawSoftAlertLine(Canvas c, float x1, float y1, float x2, float y2, float w) {
            int seg = 4;
            paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(w); paint.setStrokeCap(Paint.Cap.BUTT);
            for (int i = 0; i < seg; i++) {
                float f0 = (float) i / seg, f1 = f0 + 1f / seg;
                paint.setColor((i & 1) == 0 ? 0xFFC78F2E : 0xFF3A3F45);
                c.drawLine(x1 + (x2 - x1) * f0, y1 + (y2 - y1) * f0, x1 + (x2 - x1) * f1, y1 + (y2 - y1) * f1, paint);
            }
        }

        /** Etiqueta de preço junto ao vértice INFERIOR do tile (nunca cobre o centro). */
        void drawPricePill(Canvas c, int x, int y) {
            String price = fmt$(landCost(x, y)); // "$ 250", "$ 1.150"...
            float bx = sx(x + 1, y + 1) - tw() / 2f, by = sy(x + 1, y + 1); // vértice inferior
            float font = Math.max(10f, Math.min(15f, tw() * 0.17f));
            textPaint.setColor(0xFFFFD54A);
            textPaint.setTextSize(font);
            float padX = Math.max(7f, tw() * 0.12f);
            float twd = Math.max(textPaint.measureText(price) + padX * 2f, tw() * 0.55f);
            float tht = Math.max(15f, font * 1.65f);
            float cx = bx, cy = by - tht * 0.35f;
            paint.setStyle(Paint.Style.FILL); paint.setColor(Color.argb(205, 16, 35, 59));
            c.drawRoundRect(cx - twd / 2, cy - tht / 2, cx + twd / 2, cy + tht / 2, tht / 2, tht / 2, paint);
            paint.setStyle(Paint.Style.STROKE); paint.setColor(0xFF66D9FF); paint.setStrokeWidth(1.2f);
            c.drawRoundRect(cx - twd / 2, cy - tht / 2, cx + twd / 2, cy + tht / 2, tht / 2, tht / 2, paint);
            c.drawText(price, cx, cy + font * 0.38f, textPaint);
        }

        @Override protected void onDraw(Canvas c) {
            super.onDraw(c);
            validateCamera(); // zoom/origem inválidos ou mundo fora de alcance -> recenter()
            textPaint.setTextAlign(Paint.Align.CENTER);
            textPaint.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);

            // fundo em gradiente (céu ardósia -> base escura), shader criado 1x no onSizeChanged
            paint.setStyle(Paint.Style.FILL);
            if (bgGradient != null) paint.setShader(bgGradient); else paint.setColor(0xFF2F3E4D);
            c.drawRect(0, 0, getWidth(), getHeight(), paint);
            paint.setShader(null);

            drawGrassBase(c);

            for (int s = 0; s <= 2 * (WORLD - 1); s++) {
                for (int x = 0; x < WORLD; x++) {
                    int y = s - x;
                    if (y < 0 || y >= WORLD) continue;
                    drawTile(c, x, y);
                }
            }

            // passada de selos de preço: depois do terreno, ANTES de máquinas/funcionários
            for (int x = 0; x < WORLD; x++) for (int y = 0; y < WORLD; y++)
                if (!owned[x][y] && isAdjacentToOwned(x, y)) drawPricePill(c, x, y);

            if (hoverX >= 0 && inWorld(hoverX, hoverY) && (mode == MODE_BUILD || (mode == MODE_MOVE && selected != null))) {
                boolean ok;
                if (mode == MODE_BUILD) ok = buildType != null && canBuildAt(hoverX, hoverY) && money >= buildType.cost();
                else ok = owned[hoverX][hoverY] && machineAt(hoverX, hoverY) == null;
                diamondFill(c, hoverX, hoverY, 4f, 0, ok ? 0x6600E676 : 0x66F44336);
                diamondStroke(c, hoverX, hoverY, 3f, 0, ok ? 0xFF00E676 : 0xFFF44336, Math.max(2f, 3f * zoom));
                float hcx = sx(hoverX, hoverY) + tw() / 2f, hcy = sy(hoverX, hoverY) + th() / 2f;
                if (ok && mode == MODE_BUILD && buildType != null) {
                    // fantasma = desenho real da máquina, com alpha
                    int layer = c.saveLayerAlpha(0, 0, getWidth(), getHeight(), 120);
                    drawMachine(c, new Machine(buildType.id(), hoverX, hoverY, 0, buildType.cost(), 1));
                    c.restoreToCount(layer);
                } else if (!ok) {
                    textPaint.setColor(0xFFF44336);
                    textPaint.setTextSize(Math.max(16f, 22f * zoom));
                    c.drawText("✕", hcx, hcy, textPaint);
                }
            }
            if (selected != null && (mode == MODE_MOVE || mode == MODE_ROTATE || mode == MODE_DEMOLISH || mode == MODE_CAMERA)) {
                diamondStroke(c, selected.x, selected.y, 2f, 0, 0xFFFFFFFF, Math.max(2f, 3f * zoom));
                // anel elíptico pulsante ao redor da base (sem texto)
                long nowS = System.currentTimeMillis();
                int aS = (int) (170 + 70 * Math.sin(nowS / 300.0));
                float scx = sx(selected.x, selected.y) + tw() / 2f, scy = sy(selected.x, selected.y) + th() / 2f;
                paint.setStyle(Paint.Style.STROKE);
                paint.setColor(Color.argb(aS, 255, 213, 74));
                paint.setStrokeWidth(Math.max(2f, 2.6f * zoom));
                c.drawOval(scx - tw() * 0.54f, scy - th() * 0.16f, scx + tw() * 0.54f, scy + th() * 0.34f, paint);
            }

            // anéis expansivos de compra de parcela (transitórios, ~700ms)
            if (!ringAnims.isEmpty()) {
                long nowR = System.currentTimeMillis();
                Iterator<Map.Entry<String, Long>> itr = ringAnims.entrySet().iterator();
                while (itr.hasNext()) {
                    Map.Entry<String, Long> e = itr.next();
                    long age = nowR - e.getValue();
                    if (age >= 700) { itr.remove(); continue; }
                    float f = age / 700f;
                    String[] parts = e.getKey().split(",");
                    int rx = Integer.parseInt(parts[0]), ry = Integer.parseInt(parts[1]);
                    float rcx = sx(rx, ry) + tw() / 2f, rcy = sy(rx, ry) + th() / 2f;
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setColor(Color.argb((int) ((1f - f) * 220), 255, 176, 32));
                    paint.setStrokeWidth(Math.max(2f, 3f * zoom));
                    c.drawOval(rcx - tw() * (0.3f + 0.65f * f), rcy - th() * (0.12f + 0.3f * f),
                               rcx + tw() * (0.3f + 0.65f * f), rcy + th() * (0.28f + 0.42f * f), paint);
                }
            }

            List<Machine> sorted = new ArrayList<Machine>(machines);
            Collections.sort(sorted, new Comparator<Machine>() {
                @Override public int compare(Machine a, Machine b) { return (a.x + a.y) - (b.x + b.y); }
            });
            for (Machine m : sorted) drawMachine(c, m);
            drawWorkers(c);
        }

        void drawBelt(Canvas c, Machine m) {
            long now = System.currentTimeMillis();
            float cx = sx(m.x, m.y) + tw() / 2f, cy = sy(m.x, m.y) + th() / 2f;
            diamondFill(c, m.x, m.y, tw() * 0.08f, 0, 0xFF37474F);
            boolean xAxis = (m.rot & 1) == 0;
            float sign = (m.rot == 0 || m.rot == 1) ? 1f : -1f;
            float vx = (xAxis ? tw() / 2f : -tw() / 2f) * sign;
            float vy = (th() / 2f) * sign;
            float pxn = -vy, pyn = vx; // perpendicular (não-normalizado, escala ok)
            float plen = (float) Math.hypot(pxn, pyn);
            pxn = plen == 0 ? 0 : pxn / plen; pyn = plen == 0 ? 0 : pyn / plen;
            float railOff = th() * 0.24f;
            // pés de apoio nas pontas
            paint.setStyle(Paint.Style.FILL); paint.setColor(0xFF263238);
            c.drawRect(cx - vx * 0.8f - 3f, cy - vy * 0.8f, cx - vx * 0.8f + 3f, cy - vy * 0.8f + th() * 0.3f, paint);
            c.drawRect(cx + vx * 0.8f - 3f, cy + vy * 0.8f, cx + vx * 0.8f + 3f, cy + vy * 0.8f + th() * 0.3f, paint);
            // faixa metálica
            paint.setStyle(Paint.Style.STROKE); paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeWidth(Math.max(4f, th() * 0.46f)); paint.setColor(0xFF263238);
            c.drawLine(cx - vx * 0.85f, cy - vy * 0.85f, cx + vx * 0.85f, cy + vy * 0.85f, paint);
            paint.setStrokeWidth(Math.max(3f, th() * 0.32f)); paint.setColor(0xFF546E7A);
            c.drawLine(cx - vx * 0.85f, cy - vy * 0.85f, cx + vx * 0.85f, cy + vy * 0.85f, paint);
            // trilhos laterais
            paint.setStrokeWidth(Math.max(1.6f, th() * 0.09f)); paint.setColor(0xFF90A4AE);
            c.drawLine(cx - vx * 0.85f + pxn * railOff, cy - vy * 0.85f + pyn * railOff, cx + vx * 0.85f + pxn * railOff, cy + vy * 0.85f + pyn * railOff, paint);
            c.drawLine(cx - vx * 0.85f - pxn * railOff, cy - vy * 0.85f - pyn * railOff, cx + vx * 0.85f - pxn * railOff, cy + vy * 0.85f - pyn * railOff, paint);
            // roletes animados no sentido da rotação
            double cyc = (now / 700.0) % 1.0;
            paint.setStyle(Paint.Style.FILL);
            for (int i = 0; i < 6; i++) {
                float s = (float) (-0.8 + ((i + cyc) / 6.0) * 1.6);
                float hx = cx + vx * s, hy = cy + vy * s;
                paint.setColor(0xFFB0BEC5);
                c.drawCircle(hx, hy, Math.max(2f, th() * 0.1f), paint);
                paint.setColor(0xFF37474F);
                c.drawCircle(hx, hy, Math.max(1f, th() * 0.045f), paint);
            }
            // caixa viajando quando há máquina produtora adjacente
            boolean temProdutora = false;
            int[][] dirs = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
            for (int[] d : dirs) {
                Machine nb = inWorld(m.x + d[0], m.y + d[1]) ? machineAt(m.x + d[0], m.y + d[1]) : null;
                if (nb != null && !isBelt(nb)) temProdutora = true;
            }
            if (temProdutora) {
                float s = (float) (((now / 1500.0) % 1.0) * 1.6 - 0.8);
                drawCrateAt(c, cx + vx * s, cy + vy * s - th() * 0.42f, tw() * 0.17f);
            }
            // (sem texto flutuante na esteira)
        }

        void drawWorker(Canvas c, float wx, float wy, int idx, long now) {
            // sombra elíptica sob os pés
            paint.setStyle(Paint.Style.FILL); paint.setColor(Color.argb(60, 0, 0, 0));
            c.drawOval(wx - tw() * 0.12f, wy - th() * 0.02f, wx + tw() * 0.12f, wy + th() * 0.1f, paint);
            float bob = (float) (Math.sin(now / 280.0 + idx * 1.7) * th() * 0.05);
            float swing = (float) Math.sin(now / 180.0 + idx * 2.1);
            float wBody = tw() * 0.16f;
            float headY = wy - th() * 0.82f + bob;
            float shoulderY = wy - th() * 0.52f + bob;
            // pernas
            paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(Math.max(2f, th() * 0.09f)); paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setColor(0xFF263238);
            c.drawLine(wx - wBody * 0.35f, wy - th() * 0.3f + bob, wx - wBody * 0.45f + swing * wBody * 0.25f, wy, paint);
            c.drawLine(wx + wBody * 0.35f, wy - th() * 0.3f + bob, wx + wBody * 0.45f - swing * wBody * 0.25f, wy, paint);
            // corpo (macacão azul)
            paint.setStyle(Paint.Style.FILL); paint.setColor(0xFF1D6FB8);
            c.drawRoundRect(wx - wBody / 2, wy - th() * 0.62f + bob, wx + wBody / 2, wy - th() * 0.26f + bob, wBody * 0.3f, wBody * 0.3f, paint);
            paint.setStyle(Paint.Style.STROKE); paint.setColor(0xFF123E66); paint.setStrokeWidth(Math.max(1.2f, 1.4f * zoom));
            c.drawRoundRect(wx - wBody / 2, wy - th() * 0.62f + bob, wx + wBody / 2, wy - th() * 0.26f + bob, wBody * 0.3f, wBody * 0.3f, paint);
            // braços trabalhando (oscilando)
            paint.setStyle(Paint.Style.STROKE); paint.setColor(0xFF1D6FB8); paint.setStrokeWidth(Math.max(2f, th() * 0.1f));
            c.drawLine(wx - wBody / 2, shoulderY, wx - wBody * 0.85f, shoulderY + th() * (0.22f + 0.1f * swing), paint);
            c.drawLine(wx + wBody / 2, shoulderY, wx + wBody * 0.85f, shoulderY + th() * (0.22f - 0.1f * swing), paint);
            // cabeça + capacete
            paint.setStyle(Paint.Style.FILL); paint.setColor(0xFFF2C49B);
            c.drawCircle(wx, headY, th() * 0.16f, paint);
            paint.setColor(0xFFFFC107);
            c.drawArc(wx - th() * 0.17f, headY - th() * 0.19f, wx + th() * 0.17f, headY + th() * 0.1f, 180, 180, true, paint);
            c.drawRect(wx - th() * 0.21f, headY - th() * 0.03f, wx + th() * 0.21f, headY + th() * 0.02f, paint);
        }

        void drawWorkers(Canvas c) {
            int n = Math.min(funcionarios, 12);
            if (n <= 0) return;
            long now = System.currentTimeMillis();
            List<Machine> prod = new ArrayList<Machine>();
            for (Machine mm : machines) if (!isBelt(mm)) prod.add(mm);
            List<int[]> ownedTiles = null;
            if (prod.isEmpty()) {
                ownedTiles = new ArrayList<int[]>();
                for (int x = 0; x < WORLD; x++) for (int y = 0; y < WORLD; y++)
                    if (owned[x][y]) ownedTiles.add(new int[]{x, y});
                if (ownedTiles.isEmpty()) return;
            }
            for (int i = 0; i < n; i++) {
                float wx, wy;
                if (!prod.isEmpty()) {
                    Machine pm = prod.get(i % prod.size());
                    double ang = i * 2.39996 + pm.x * 0.7 + pm.y;
                    float rad = tw() * 0.46f;
                    wx = sx(pm.x, pm.y) + tw() / 2f + (float) (Math.cos(ang) * rad);
                    wy = sy(pm.x, pm.y) + th() / 2f + (float) (Math.sin(ang) * rad * 0.5);
                } else {
                    int[] t = ownedTiles.get((i * 7 + 3) % ownedTiles.size());
                    wx = sx(t[0], t[1]) + tw() / 2f + ((i * 37) % 5 - 2) * tw() * 0.08f;
                    wy = sy(t[0], t[1]) + th() / 2f + ((i * 53) % 5 - 2) * th() * 0.12f;
                }
                c.save(); c.translate(wx, wy); c.scale(0.78f, 0.78f); c.translate(-wx, -wy);
                drawWorker(c, wx, wy, i, now);
                c.restore();
            }
        }

        void drawSmoke(Canvas c, Machine m, float x, float y) {
            if (!m.emCiclo) return;
            long now = System.currentTimeMillis();
            int seed = Math.abs(m.typeId.hashCode() * 31 + m.x * 17 + m.y * 13);
            paint.setStyle(Paint.Style.FILL);
            for (int i = 0; i < 3; i++) {
                float ph = ((now + seed * 613L + i * 700L) % 2100L) / 2100f;
                float r = th() * (0.14f + ph * 0.3f);
                paint.setColor(Color.argb((int) ((1f - ph) * 150), 210, 215, 220));
                c.drawCircle(x + ph * th() * 0.5f, y - ph * th() * 1.15f, Math.max(2f, r), paint);
            }
        }

        void drawCylinder(Canvas c, float cx, float baseY, float w, float h, int color) {
            paint.setStyle(Paint.Style.FILL); paint.setColor(color);
            c.drawRect(cx - w / 2, baseY - h, cx + w / 2, baseY, paint);
            paint.setColor(darken(color, 1.18f));
            c.drawOval(cx - w / 2, baseY - h - w * 0.2f, cx + w / 2, baseY - h + w * 0.2f, paint);
            paint.setStyle(Paint.Style.STROKE); paint.setColor(0xFF1B2530); paint.setStrokeWidth(Math.max(1.2f, 1.6f * zoom));
            c.drawRect(cx - w / 2, baseY - h, cx + w / 2, baseY, paint);
            c.drawOval(cx - w / 2, baseY - h - w * 0.2f, cx + w / 2, baseY - h + w * 0.2f, paint);
            paint.setColor(0xFF37474F);
            c.drawLine(cx - w / 2, baseY - h * 0.55f, cx + w / 2, baseY - h * 0.55f, paint);
        }

        /** Decoração reconhecível por tipo (animações determinísticas por tempo real). */
        void drawDecor(Canvas c, Machine m, float ccx, float topY, float lift,
                       float R_x, float R_y, float B_x, float B_y, float L_x, float L_y,
                       float chx, float chy, float chh) {
            long now = System.currentTimeMillis();
            float FRx = (R_x + B_x) / 2f, FRy = (R_y + B_y) / 2f + lift * 0.5f;
            float FLx = (L_x + B_x) / 2f, FLy = (L_y + B_y) / 2f + lift * 0.5f;
            switch (m.typeId) {
                case "serraria": {
                    float r = tw() * 0.16f;
                    paint.setStyle(Paint.Style.FILL); paint.setColor(0xFFCFD8DC);
                    c.drawCircle(FRx, FRy, r, paint);
                    paint.setStyle(Paint.Style.STROKE); paint.setColor(0xFF37474F); paint.setStrokeWidth(Math.max(1.5f, 2f * zoom));
                    double a0 = now / 90.0;
                    for (int k = 0; k < 3; k++) {
                        double a = a0 + k * Math.PI / 3;
                        c.drawLine(FRx, FRy, FRx + (float) (Math.cos(a) * r), FRy + (float) (Math.sin(a) * r), paint);
                    }
                    paint.setStyle(Paint.Style.FILL); paint.setColor(0xFF263238);
                    c.drawCircle(FRx, FRy, Math.max(2f, r * 0.25f), paint);
                    // pilha de toras
                    paint.setColor(0xFF8D6E63);
                    for (int i = 0; i < 3; i++)
                        c.drawOval(FLx - tw() * 0.16f + i * tw() * 0.11f, FLy - th() * 0.12f, FLx - tw() * 0.04f + i * tw() * 0.11f, FLy + th() * 0.16f, paint);
                    paint.setColor(0xFFD7CCC8);
                    for (int i = 0; i < 3; i++)
                        c.drawCircle(FLx - tw() * 0.1f + i * tw() * 0.11f, FLy + th() * 0.02f, Math.max(1.5f, th() * 0.07f), paint);
                    break;
                }
                case "marcenaria": {
                    paint.setStyle(Paint.Style.FILL);
                    for (int i = 0; i < 3; i++) {
                        paint.setColor(i == 1 ? 0xFFB07D45 : 0xFFC79A63);
                        c.drawRect(FRx - tw() * 0.2f, FRy - th() * (0.3f - i * 0.16f), FRx + tw() * 0.2f, FRy - th() * (0.18f - i * 0.16f), paint);
                    }
                    drawCrateAt(c, ccx, topY + th() * 0.12f, tw() * 0.17f);
                    break;
                }
                case "fundicao": {
                    float pulse = 0.5f + 0.5f * (float) Math.sin(now / 210.0);
                    paint.setStyle(Paint.Style.FILL);
                    paint.setColor(Color.argb((int) (130 + 90 * pulse), 255, 122, 26));
                    c.drawOval(FRx - tw() * 0.17f, FRy - th() * 0.24f, FRx + tw() * 0.17f, FRy + th() * 0.24f, paint);
                    paint.setColor(Color.argb(220, 255, 193, 7));
                    c.drawOval(FRx - tw() * 0.09f, FRy - th() * 0.11f, FRx + tw() * 0.09f, FRy + th() * 0.11f, paint);
                    drawSmoke(c, m, chx, chy - chh);
                    break;
                }
                case "oficina_mecanica": {
                    float r = tw() * 0.15f;
                    c.save(); c.translate(FRx, FRy); c.rotate((now / 14f) % 360f);
                    paint.setStyle(Paint.Style.FILL); paint.setColor(0xFF90A4AE);
                    for (int k = 0; k < 8; k++) {
                        c.save(); c.rotate(k * 45f);
                        c.drawRect(r * 0.72f, -r * 0.2f, r * 1.18f, r * 0.2f, paint);
                        c.restore();
                    }
                    c.drawCircle(0, 0, r * 0.82f, paint);
                    paint.setColor(0xFF37474F);
                    c.drawCircle(0, 0, r * 0.3f, paint);
                    c.restore();
                    break;
                }
                case "ferramentaria": {
                    // bigorna
                    paint.setStyle(Paint.Style.FILL); paint.setColor(0xFF37474F);
                    c.drawRect(FLx - tw() * 0.16f, FLy - th() * 0.05f, FLx + tw() * 0.16f, FLy + th() * 0.08f, paint);
                    c.drawRect(FLx - tw() * 0.07f, FLy + th() * 0.08f, FLx + tw() * 0.07f, FLy + th() * 0.2f, paint);
                    c.drawRect(FLx - tw() * 0.12f, FLy + th() * 0.2f, FLx + tw() * 0.12f, FLy + th() * 0.27f, paint);
                    float hornX = FLx + tw() * 0.16f;
                    Path horn = new Path();
                    horn.moveTo(hornX, FLy - th() * 0.02f); horn.lineTo(hornX + tw() * 0.13f, FLy + th() * 0.01f); horn.lineTo(hornX, FLy + th() * 0.06f); horn.close();
                    c.drawPath(horn, paint);
                    // martelo oscilando
                    float hang = (float) Math.sin(now / 260.0) * 0.5f;
                    c.save(); c.translate(FLx, FLy - th() * 0.05f); c.rotate((float) Math.toDegrees(hang));
                    paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(Math.max(2f, 2.6f * zoom)); paint.setColor(0xFF8D6E63);
                    c.drawLine(0, 0, tw() * 0.05f, -th() * 0.42f, paint);
                    paint.setStyle(Paint.Style.FILL); paint.setColor(0xFF78909C);
                    c.drawRect(-tw() * 0.09f, -th() * 0.52f, tw() * 0.15f, -th() * 0.38f, paint);
                    c.restore();
                    break;
                }
                case "moinho": {
                    float hubX = ccx, hubY = topY - th() * 0.85f;
                    paint.setStyle(Paint.Style.STROKE); paint.setColor(0xFF546E7A); paint.setStrokeWidth(Math.max(2f, 3f * zoom));
                    c.drawLine(ccx, topY + th() * 0.1f, hubX, hubY, paint);
                    c.save(); c.translate(hubX, hubY); c.rotate((now / 16f) % 360f);
                    paint.setStyle(Paint.Style.FILL); paint.setColor(0xFFECEFF1);
                    for (int k = 0; k < 4; k++) {
                        c.save(); c.rotate(k * 90f);
                        c.drawRect(-tw() * 0.045f, -th() * 0.95f, tw() * 0.045f, 0, paint);
                        c.restore();
                    }
                    paint.setColor(0xFF37474F);
                    c.drawCircle(0, 0, Math.max(2.5f, th() * 0.12f), paint);
                    c.restore();
                    drawCylinder(c, L_x - tw() * 0.1f, L_y + lift * 0.55f, tw() * 0.2f, th() * 0.95f, 0xFF90A4AE);
                    break;
                }
                case "fabrica_alimentos": {
                    drawCylinder(c, L_x - tw() * 0.08f, L_y + lift * 0.5f, tw() * 0.2f, th() * 0.9f, 0xFFB0BEC5);
                    drawCylinder(c, R_x + tw() * 0.06f, R_y + lift * 0.5f, tw() * 0.2f, th() * 0.75f, 0xFF90A4AE);
                    drawCrateAt(c, FRx, FRy + th() * 0.05f, tw() * 0.16f);
                    break;
                }
                case "fabrica_circuitos": {
                    paint.setStyle(Paint.Style.FILL); paint.setColor(0xFF0E4D2E);
                    c.drawPath(diamond(m.x, m.y, tw() * 0.3f, lift + 2f), paint);
                    paint.setStyle(Paint.Style.STROKE); paint.setColor(0xFF66D9FF); paint.setStrokeWidth(Math.max(1.2f, 1.6f * zoom));
                    c.drawLine(ccx - tw() * 0.22f, topY + th() * 0.02f, ccx + tw() * 0.22f, topY + th() * 0.02f, paint);
                    c.drawLine(ccx - tw() * 0.12f, topY - th() * 0.12f, ccx - tw() * 0.12f, topY + th() * 0.02f, paint);
                    c.drawLine(ccx + tw() * 0.14f, topY + th() * 0.02f, ccx + tw() * 0.14f, topY + th() * 0.14f, paint);
                    for (int i = 0; i < 3; i++) {
                        boolean on = ((now / 450 + i) % 2) == 0;
                        paint.setStyle(Paint.Style.FILL);
                        paint.setColor(on ? 0xFF00E676 : 0xFF37474F);
                        c.drawCircle(ccx + (i - 1) * tw() * 0.16f, topY + th() * 0.22f, Math.max(2f, th() * 0.09f), paint);
                    }
                    break;
                }
                case "montadora": {
                    float bx = ccx - tw() * 0.18f, by = topY + th() * 0.05f;
                    float seg = tw() * 0.34f;
                    float a1 = -0.9f + (float) Math.sin(now / 600.0) * 0.55f;
                    float jx = bx + (float) (Math.cos(a1) * seg), jy = by + (float) (Math.sin(a1) * seg);
                    float a2 = a1 + 0.8f + (float) Math.sin(now / 600.0 + 1.2) * 0.5f;
                    float ex = jx + (float) (Math.cos(a2) * seg * 0.8f), ey = jy + (float) (Math.sin(a2) * seg * 0.8f);
                    paint.setStyle(Paint.Style.STROKE); paint.setStrokeCap(Paint.Cap.ROUND);
                    paint.setColor(0xFF1B2530); paint.setStrokeWidth(Math.max(4f, th() * 0.2f));
                    c.drawLine(bx, by, jx, jy, paint); c.drawLine(jx, jy, ex, ey, paint);
                    paint.setColor(0xFFFF9E1B); paint.setStrokeWidth(Math.max(2.5f, th() * 0.12f));
                    c.drawLine(bx, by, jx, jy, paint); c.drawLine(jx, jy, ex, ey, paint);
                    paint.setStyle(Paint.Style.FILL); paint.setColor(0xFF3EC6E0);
                    c.drawCircle(bx, by, Math.max(2.5f, th() * 0.13f), paint);
                    c.drawCircle(jx, jy, Math.max(2.5f, th() * 0.13f), paint);
                    paint.setStyle(Paint.Style.STROKE); paint.setColor(0xFF66D9FF); paint.setStrokeWidth(Math.max(1.6f, 2f * zoom));
                    c.drawLine(ex, ey, ex + th() * 0.14f, ey + th() * 0.16f, paint);
                    c.drawLine(ex, ey, ex - th() * 0.14f, ey + th() * 0.16f, paint);
                    break;
                }
                case "refinaria_avancada": {
                    drawCylinder(c, L_x - tw() * 0.06f, L_y + lift * 0.5f, tw() * 0.24f, th() * 1.05f, 0xFF78909C);
                    drawCylinder(c, R_x + tw() * 0.04f, R_y + lift * 0.5f, tw() * 0.24f, th() * 0.9f, 0xFF90A4AE);
                    if (m.emCiclo) {
                        paint.setStyle(Paint.Style.FILL); paint.setColor(0x9966D9FF);
                        for (int i = 0; i < 3; i++) {
                            float ph = ((now + i * 650L) % 1800L) / 1800f;
                            c.drawCircle(R_x + tw() * 0.04f + (i - 1) * tw() * 0.06f, R_y + lift * 0.5f - th() * 0.95f - ph * th() * 0.5f, Math.max(1.6f, th() * (0.05f + ph * 0.07f)), paint);
                        }
                    }
                    break;
                }
                case "lab_tec": {
                    float r = tw() * 0.27f;
                    paint.setStyle(Paint.Style.FILL); paint.setColor(0xFF3EC6E0);
                    c.drawArc(ccx - r, topY - r * 0.85f, ccx + r, topY + r * 0.45f, 180, 180, true, paint);
                    paint.setStyle(Paint.Style.STROKE); paint.setColor(0xFF9BEAFF); paint.setStrokeWidth(Math.max(1.4f, 1.8f * zoom));
                    c.drawArc(ccx - r, topY - r * 0.85f, ccx + r, topY + r * 0.45f, 180, 180, false, paint);
                    paint.setColor(0xFFECEFF1);
                    c.drawLine(ccx, topY - r * 0.85f, ccx, topY - r * 0.85f - th() * 0.55f, paint);
                    boolean bloc = ((now / 500) % 2) == 0;
                    paint.setStyle(Paint.Style.FILL); paint.setColor(bloc ? 0xFFF44336 : 0xFF66D9FF);
                    c.drawCircle(ccx, topY - r * 0.85f - th() * 0.6f, Math.max(2.2f, th() * 0.11f), paint);
                    drawSmoke(c, m, chx, chy - chh);
                    break;
                }
                default: {
                    // fallback genérico (id futuro): janelas acesas por hash
                    paint.setStyle(Paint.Style.FILL); paint.setColor(0xFFFFD54A);
                    c.drawRect(FRx - tw() * 0.1f, FRy - th() * 0.12f, FRx + tw() * 0.1f, FRy + th() * 0.1f, paint);
                    c.drawRect(FLx - tw() * 0.1f, FLy - th() * 0.12f, FLx + tw() * 0.1f, FLy + th() * 0.1f, paint);
                    break;
                }
            }
        }

        void drawPopDust(Canvas c, Machine m) {
            String key = m.typeId + "@" + m.x + "," + m.y;
            Long st = popAnims.get(key);
            if (st == null) return;
            long age = System.currentTimeMillis() - st;
            if (age >= 600) { popAnims.remove(key); return; }
            float f = age / 600f;
            float gx = sx(m.x, m.y) + tw() / 2f, gy = sy(m.x, m.y) + th() / 2f;
            paint.setStyle(Paint.Style.FILL);
            for (int i = 0; i < 6; i++) {
                double a = i * Math.PI / 3.0 + (m.x * 7 + m.y * 13) % 3;
                float dist = tw() * (0.15f + 0.4f * f);
                paint.setColor(Color.argb((int) ((1f - f) * 160), 214, 202, 180));
                c.drawCircle(gx + (float) (Math.cos(a) * dist), gy + (float) (Math.sin(a) * dist * 0.5),
                        Math.max(2f, th() * (0.07f + 0.11f * f)), paint);
            }
        }

        void drawMachine(Canvas c, Machine m) {
            if (isBelt(m)) { drawBelt(c, m); drawPopDust(c, m); return; }
            // pop de construção: escala 0,85 -> 1 em 600ms (mapa transitório, não salvo)
            String key = m.typeId + "@" + m.x + "," + m.y;
            Long st = popAnims.get(key);
            boolean saved = false;
            if (st != null) {
                long age = System.currentTimeMillis() - st;
                if (age < 600) {
                    float t = age / 600f;
                    float sc = 0.85f + 0.15f * t;
                    float gx = sx(m.x, m.y) + tw() / 2f, gy = sy(m.x, m.y) + th() / 2f;
                    c.save(); c.translate(gx, gy); c.scale(sc, sc); c.translate(-gx, -gy);
                    saved = true;
                } else popAnims.remove(key);
            }
            drawMachineInner(c, m);
            if (saved) c.restore();
            drawPopDust(c, m);
        }

        void drawMachineInner(Canvas c, Machine m) {
            MachineType t = typeById(m.typeId);
            if (t == null) {
                GameData.Maquina def = GameData.maquinaPorId(m.typeId);
                if (def == null) return;
                t = new MachineType(def, shortLabel(m.typeId, def.nome), colorFor(m.typeId), roofFor(m.typeId));
            }
            int x = m.x, y = m.y;
            float inset = tw() * 0.03f, lift = th() * 1.4f; // low-poly grande: ~1,4x altura do tile, base ancorada
            Path top = diamond(x, y, inset, lift);
            float tX = sx(x, y) + tw() / 2f;
            float rX = sx(x + 1, y), rY = sy(x + 1, y) - lift;
            float bX = sx(x + 1, y + 1) - tw() / 2f, bY = sy(x + 1, y + 1) - lift;
            float lX = sx(x, y + 1), lY = sy(x, y + 1) - lift;
            float ccx = sx(x, y) + tw() / 2f, ccy = sy(x, y) + th() / 2f - lift;
            float k = Math.max(0.3f, 1f - inset / (tw() / 2f));
            float T_x = ccx + (tX - ccx) * k;
            float R_x = ccx + (rX - ccx) * k, R_y = ccy + (rY - ccy) * k;
            float B_x = ccx + (bX - ccx) * k, B_y = ccy + (bY - ccy) * k;
            float L_x = ccx + (lX - ccx) * k, L_y = ccy + (lY - ccy) * k;
            float T_y = ccy - (th() / 2f) * k;
            float topY = T_y;

            // sombra projetada no chão
            float gCx = sx(x, y) + tw() / 2f, gCy = sy(x, y) + th() / 2f;
            paint.setStyle(Paint.Style.FILL); paint.setColor(Color.argb(80, 0, 0, 0));
            c.drawOval(gCx - tw() * 0.44f, gCy - th() * 0.05f, gCx + tw() * 0.44f, gCy + th() * 0.42f, paint);

            paint.setStyle(Paint.Style.FILL);
            Path left = new Path(); left.moveTo(L_x, L_y); left.lineTo(B_x, B_y);
            left.lineTo(B_x, B_y + lift); left.lineTo(L_x, L_y + lift); left.close();
            paint.setColor(darken(t.color, 0.75f)); c.drawPath(left, paint);
            Path right = new Path(); right.moveTo(R_x, R_y); right.lineTo(B_x, B_y);
            right.lineTo(B_x, B_y + lift); right.lineTo(R_x, R_y + lift); right.close();
            paint.setColor(darken(t.color, 0.55f)); c.drawPath(right, paint);
            paint.setColor(t.roof); c.drawPath(top, paint);
            // contorno escuro nas 3 faces
            paint.setStyle(Paint.Style.STROKE); paint.setColor(0xFF1B2530); paint.setStrokeWidth(Math.max(1.4f, 1.8f * zoom));
            c.drawPath(left, paint); c.drawPath(right, paint); c.drawPath(top, paint);

            float[] cornerX = {T_x, R_x, B_x, L_x}, cornerY = {T_y, R_y, B_y, L_y};
            int ci = m.rot & 3;
            float chx = ccx + (cornerX[ci] - ccx) * 0.55f;
            float chy = ccy + (cornerY[ci] - ccy) * 0.55f;
            float chw = Math.max(3f, tw() * 0.09f), chh = th() * 0.55f;
            paint.setColor(0xFF8D9299);
            c.drawRect(chx - chw / 2, chy - chh, chx + chw / 2, chy + chh * 0.2f, paint);
            paint.setColor(0xFF5B6066);
            c.drawRect(chx - chw / 2, chy - chh, chx + chw / 2, chy - chh * 0.72f, paint);

            float doorW = tw() * 0.14f, doorH = th() * 0.5f;
            paint.setColor(0xFF26313D);
            float dx0 = B_x - doorW * 1.1f, dy0 = B_y + lift - doorH;
            Path door = new Path();
            door.moveTo(dx0, dy0 + doorH * 0.25f); door.lineTo(dx0 + doorW, dy0);
            door.lineTo(dx0 + doorW, dy0 + doorH); door.lineTo(dx0, dy0 + doorH); door.close();
            c.drawPath(door, paint);

            // janelas ciano como paralelogramos nas duas faces
            paint.setStyle(Paint.Style.FILL); paint.setColor(Color.argb(235, 127, 227, 255));
            // face direita (R->B)
            Path wr = new Path();
            wr.moveTo(R_x + (B_x - R_x) * 0.28f, R_y + (B_y - R_y) * 0.28f + lift * 0.42f);
            wr.lineTo(R_x + (B_x - R_x) * 0.62f, R_y + (B_y - R_y) * 0.62f + lift * 0.42f);
            wr.lineTo(R_x + (B_x - R_x) * 0.62f, R_y + (B_y - R_y) * 0.62f + lift * 0.68f);
            wr.lineTo(R_x + (B_x - R_x) * 0.28f, R_y + (B_y - R_y) * 0.28f + lift * 0.68f);
            wr.close(); c.drawPath(wr, paint);
            // face esquerda (L->B)
            Path wl = new Path();
            wl.moveTo(L_x + (B_x - L_x) * 0.3f, L_y + (B_y - L_y) * 0.3f + lift * 0.42f);
            wl.lineTo(L_x + (B_x - L_x) * 0.58f, L_y + (B_y - L_y) * 0.58f + lift * 0.42f);
            wl.lineTo(L_x + (B_x - L_x) * 0.58f, L_y + (B_y - L_y) * 0.58f + lift * 0.68f);
            wl.lineTo(L_x + (B_x - L_x) * 0.3f, L_y + (B_y - L_y) * 0.3f + lift * 0.68f);
            wl.close(); c.drawPath(wl, paint);

            // decoração específica do tipo (serra, fornalha, engrenagem, pás, cúpula...)
            drawDecor(c, m, ccx, topY, lift, R_x, R_y, B_x, B_y, L_x, L_y, chx, chy, chh);

            // LED de estado (verde produzindo / vermelho ociosa)
            long nowLed = System.currentTimeMillis();
            paint.setStyle(Paint.Style.FILL);
            if (m.emCiclo) paint.setColor(((nowLed / 400) % 2) == 0 ? 0xFF00E676 : 0xFF69F0AE);
            else paint.setColor(0xFFF44336);
            c.drawCircle(R_x - tw() * 0.06f, R_y + lift * 0.3f, Math.max(2.4f, 3.2f * zoom), paint);

            // pips de nível dourados na base frontal, com contorno escuro
            if (m.nivel > 1) {
                paint.setStyle(Paint.Style.FILL);
                for (int i = 0; i < m.nivel; i++) {
                    float px2 = ccx + (i - (m.nivel - 1) / 2f) * tw() * 0.13f;
                    float py2 = B_y + lift - th() * 0.14f;
                    float rad = Math.max(2.4f, 3.2f * zoom);
                    paint.setColor(0xFF1B2530);
                    c.drawCircle(px2, py2, rad + Math.max(1.2f, 1.4f * zoom), paint);
                    paint.setColor(0xFFFFD54A);
                    c.drawCircle(px2, py2, rad, paint);
                }
            }

            // barra de progresso COLADA na fachada, logo abaixo do telhado
            float barY = B_y + lift * 0.16f;
            if (m.emCiclo) {
                double ciclo = cicloEfetivo(m);
                double frac = ciclo > 0 ? Math.min(1.0, m.progresso / ciclo) : 0;
                float bw = tw() * 0.46f, bh = Math.max(3f, th() * 0.16f);
                paint.setStyle(Paint.Style.FILL); paint.setColor(0xFF26313D);
                c.drawRoundRect(ccx - bw / 2, barY, ccx + bw / 2, barY + bh, bh / 2, bh / 2, paint);
                paint.setStyle(Paint.Style.STROKE); paint.setColor(0xFF66D9FF); paint.setStrokeWidth(Math.max(1f, 1.3f * zoom));
                c.drawRoundRect(ccx - bw / 2, barY, ccx + bw / 2, barY + bh, bh / 2, bh / 2, paint);
                paint.setStyle(Paint.Style.FILL); paint.setColor(0xFF00E676);
                c.drawRoundRect(ccx - bw / 2, barY, ccx - bw / 2 + (float) (bw * frac), barY + bh, bh / 2, bh / 2, paint);
            } // ociosa: LED vermelho na fachada (sem texto)
        }

        int darken(int color, float f) {
            int r = (int) (((color >> 16) & 0xFF) * f), g = (int) (((color >> 8) & 0xFF) * f), b = (int) ((color & 0xFF) * f);
            return 0xFF000000 | (r << 16) | (g << 8) | b;
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            scaleDet.onTouchEvent(e);
            if (scaleDet.isInProgress()) { moved = true; activePointer = -1; return true; }
            int idx = e.findPointerIndex(activePointer);
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    activePointer = e.getPointerId(0);
                    downX = lastX = e.getX(); downY = lastY = e.getY(); moved = false;
                    updateHover(e.getX(), e.getY());
                    break;
                case MotionEvent.ACTION_POINTER_DOWN:
                    moved = true; activePointer = -1;
                    break;
                case MotionEvent.ACTION_POINTER_UP:
                    moved = true;
                    if (e.getPointerId(e.getActionIndex()) == activePointer) {
                        activePointer = -1;
                        int other = e.getActionIndex() == 0 && e.getPointerCount() > 1 ? 1 : 0;
                        if (e.getPointerCount() > 1) {
                            lastX = e.getX(other); lastY = e.getY(other);
                            downX = lastX; downY = lastY;
                        }
                    }
                    break;
                case MotionEvent.ACTION_MOVE: {
                    if (idx < 0) break;
                    float px = e.getX(idx), py = e.getY(idx);
                    if (!moved && Math.hypot(px - downX, py - downY) > dp(14)) moved = true;
                    if (moved) {
                        originX += px - lastX; originY += py - lastY;
                        clampOrigin(); // arrasto nunca joga o mapa para fora do alcance
                        lastX = px; lastY = py;
                        updateHover(px, py);
                        invalidate();
                    } else {
                        updateHover(px, py);
                    }
                    break;
                }
                case MotionEvent.ACTION_UP:
                    if (!moved && idx >= 0) {
                        float px = e.getX(idx), py = e.getY(idx);
                        int[] cell = screenToCell(px, py);
                        updateHover(px, py);
                        onCellTap(cell[0], cell[1]);
                    }
                    moved = false; activePointer = -1;
                    break;
                case MotionEvent.ACTION_CANCEL:
                    moved = false; activePointer = -1; break;
            }
            return true;
        }

        void clearHover() { hoverX = hoverY = -1; }

        void updateHover(float px, float py) {
            int[] cell = screenToCell(px, py);
            if (cell[0] != hoverX || cell[1] != hoverY) {
                hoverX = cell[0]; hoverY = cell[1];
                invalidate();
            }
        }
    }
}
