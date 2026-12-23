package hq.android;

import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.SwitchCompat;

import java.io.File;

import hq.core.PageCache;

/** Tela de configurações do leitor. Tudo é salvo na hora. */
public class SettingsActivity extends AppCompatActivity {
    private Settings s;
    private LinearLayout list;
    private TextView cacheSub;
    private TextView syncSub;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setTitle("Configurações");
        if (getSupportActionBar() != null) getSupportActionBar().setDisplayHomeAsUpEnabled(true);
        s = new Settings(this);

        ScrollView sv = new ScrollView(this);
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(0, dp(4), 0, dp(24));
        sv.addView(list, new ViewGroup.LayoutParams(-1, -2));
        setContentView(sv);
        build();
    }

    @Override
    public boolean onOptionsItemSelected(@NonNull MenuItem item) {
        if (item.getItemId() == android.R.id.home) { finish(); return true; }
        return super.onOptionsItemSelected(item);
    }

    private void build() {
        list.removeAllViews();

        header("Biblioteca");
        choice("Colunas na grade de capas", "cols", Settings.COLUMNS, 0,
                "Automático ajusta pelo tamanho da tela. Menos colunas = capas maiores.");
        toggle("Usar o ComicInfo.xml (série e número)",
                "Dá título e coleção aos quadrinhos novos que tenham esses dados. Nomes que você mudou não são alterados.",
                "comicInfo", true);
        syncSub = action("Pasta de sincronização", syncText(), this::askSyncDir);

        header("Virar páginas");
        toggle("Virar deslizando o dedo",
                "Desligado: a página só vira com um toque na lateral. Ligado: também vira ao deslizar, mas o zoom pode virar página sem querer.",
                "swipe", false);
        choice("Largura das zonas de toque", "zone", Settings.ZONES, 1,
                "Parte da tela, em cada lado, que vira a página. O meio abre o menu.");
        toggle("Inverter os lados do toque",
                "Ligado: direita volta e esquerda avança.", "invertTap", false);
        toggle("Virar com toque mesmo com zoom",
                "Desligado: com zoom, o toque nas laterais não vira a página (só o meio abre o menu).",
                "tapZoomed", true);
        toggle("Botões de volume viram a página",
                "Volume − avança, volume + volta.", "volume", true);
        choice("Toque longo na página", "longpress", Settings.LONG_PRESS, 0,
                "Segurar o dedo sem mover. Escolha uma ação ou deixe em Nada.");
        toggle("Vibração leve ao virar", "Usa a vibração de toque do aparelho, se estiver ligada no sistema.",
                "haptic", false);

        header("Zoom");
        toggle("Toque duplo dá zoom",
                "Ligado: o toque nas laterais passa a esperar um instante para saber se é toque duplo.",
                "dbltap", false);
        choice("Zoom máximo", "maxzoom", Settings.MAX_ZOOMS, 2,
                "Pinça: afastar os dedos aproxima, juntar os dedos afasta.");

        header("Leitura");
        choice("Efeito ao virar página", "fx", Settings.EFFECTS, 0, null);
        toggle("Modo duas páginas", "Mostra duas páginas lado a lado.", "two", false);
        toggle("Capa sozinha no modo duas páginas",
                "A primeira página fica sozinha, como numa revista.", "coverAlone", true);
        choice("Ao avançar na última página", "nextEd", Settings.NEXT_EDITION, 0,
                "Toque na lateral (ou volume) depois da última página abre a próxima edição da mesma coleção.");
        toggle("Pular as edições já lidas ao abrir a próxima", null, "nextSkip", false);
        toggle("Duas páginas automático ao deitar o celular",
                "Em paisagem liga o modo duas páginas; em pé, desliga. Substitui a opção acima.", "autoTwo", false);
        toggle("Modo mangá", "Lê da direita para a esquerda.", "rtl", false);

        header("Tela");
        toggle("Manter a tela ligada ao ler", null, "keepOn", true);
        toggle("Esconder as barras do sistema ao ler",
                "Tela cheia; as barras voltam quando você toca no meio.", "immersive", true);
        choice("Orientação", "orient", Settings.ORIENTATIONS, 0, null);
        choice("Brilho no leitor", "bright", Settings.BRIGHTNESS, 0, "Vale só dentro do leitor.");
        choice("Tom da página", "tone", Settings.TONES, 0,
                "Sépia e luz amarelada cansam menos a vista à noite.");

        header("Memória e qualidade");
        choice("Qualidade das páginas", "quality", Settings.QUALITIES, 1,
                "Se o app fechar sozinho em quadrinhos pesados, escolha Economia.");
        choice("Tamanho máximo do cache de páginas", "cacheMb", Settings.CACHE_LIMITS, 2,
                "Os quadrinhos lidos há mais tempo saem do cache primeiro.");

        header("Manutenção");
        cacheSub = action("Limpar o cache de páginas", cacheText(), this::clearCache);
        action("Restaurar configurações padrão", "Volta tudo para o jeito original.", this::confirmReset);
    }

    // ------------------------------------------------------------------ linhas

    private void header(String text) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(13);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setTextColor(Color.parseColor("#E5A00D"));
        t.setPadding(dp(16), dp(20), dp(16), dp(6));
        list.addView(t);
    }

    private LinearLayout row(String title, String subtitle, TextView[] subOut) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(16), dp(10), dp(16), dp(10));
        TypedValue tv = new TypedValue();
        getTheme().resolveAttribute(android.R.attr.selectableItemBackground, tv, true);
        row.setBackgroundResource(tv.resourceId);

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView t = new TextView(this);
        t.setText(title);
        t.setTextSize(16);
        texts.addView(t);
        TextView sub = new TextView(this);
        sub.setTextSize(12);
        sub.setTextColor(Color.parseColor("#9A9BA3"));
        if (subtitle == null) sub.setVisibility(View.GONE); else sub.setText(subtitle);
        texts.addView(sub);
        row.addView(texts, new LinearLayout.LayoutParams(0, -2, 1f));
        if (subOut != null) subOut[0] = sub;
        list.addView(row, new LinearLayout.LayoutParams(-1, -2));
        return row;
    }

    private void toggle(String title, String subtitle, final String key, boolean def) {
        LinearLayout row = row(title, subtitle, null);
        final SwitchCompat sw = new SwitchCompat(this);
        sw.setChecked(s.p.getBoolean(key, def));
        sw.setOnCheckedChangeListener((v, checked) -> s.p.edit().putBoolean(key, checked).apply());
        row.addView(sw);
        row.setOnClickListener(v -> sw.toggle());
    }

    private void choice(String title, final String key, final String[] options, final int def, String hint) {
        final TextView[] sub = new TextView[1];
        LinearLayout row = row(title, null, sub);
        final String hintText = hint == null ? "" : "\n" + hint;
        Runnable refresh = () -> {
            int i = s.p.getInt(key, def);
            if (i < 0 || i >= options.length) i = def;
            sub[0].setVisibility(View.VISIBLE);
            sub[0].setText(options[i] + hintText);
        };
        refresh.run();
        row.setOnClickListener(v -> {
            int cur = s.p.getInt(key, def);
            if (cur < 0 || cur >= options.length) cur = def;
            new AlertDialog.Builder(this)
                    .setTitle(title)
                    .setSingleChoiceItems(options, cur, (d, which) -> {
                        s.p.edit().putInt(key, which).apply();
                        refresh.run();
                        d.dismiss();
                    })
                    .show();
        });
    }

    private TextView action(String title, String subtitle, final Runnable run) {
        TextView[] sub = new TextView[1];
        LinearLayout row = row(title, subtitle, sub);
        row.setOnClickListener(v -> run.run());
        return sub[0];
    }

    // ------------------------------------------------------------- manutenção

    private String syncText() {
        String d = s.syncDir();
        return (d.isEmpty() ? "Desativada" : d) + "\nA mesma pasta que o Syncthing, o Drive ou o Nextcloud sincronizam com o notebook.";
    }

    private void askSyncDir() {
        final android.widget.EditText et = new android.widget.EditText(this);
        et.setHint("/storage/emulated/0/Sync/LeitorHQ");
        et.setText(s.syncDir());
        et.setSingleLine(true);
        new AlertDialog.Builder(this)
                .setTitle("Pasta de sincronização")
                .setMessage("Digite o caminho da pasta. Ela precisa ser a mesma que é sincronizada com o notebook. "
                        + "O app usa a permissão de arquivos (a mesma de escanear).")
                .setView(et)
                .setPositiveButton("Salvar", (d, w) -> {
                    s.p.edit().putString("syncDir", et.getText().toString().trim()).apply();
                    syncSub.setText(syncText());
                })
                .setNeutralButton("Desativar", (d, w) -> {
                    s.p.edit().remove("syncDir").apply();
                    syncSub.setText(syncText());
                })
                .setNegativeButton("Cancelar", null)
                .show();
    }

    private String cacheText() {
        long bytes = PageCache.sizeOf(HqApp.pagesDir);
        return "Ocupando " + (bytes / (1024 * 1024)) + " MB. Liberar não apaga seus quadrinhos.";
    }

    private void clearCache() {
        File[] kids = HqApp.pagesDir.listFiles();
        if (kids != null) for (File k : kids) PageCache.deleteRecursive(k);
        cacheSub.setText(cacheText());
        Toast.makeText(this, "Cache limpo", Toast.LENGTH_SHORT).show();
    }

    private void confirmReset() {
        new AlertDialog.Builder(this)
                .setTitle("Restaurar configurações?")
                .setMessage("Todas as opções voltam ao padrão. Sua biblioteca e seus marcadores não mudam.")
                .setPositiveButton("Restaurar", (d, w) -> {
                    s.resetAll();
                    build();
                    Toast.makeText(this, "Configurações restauradas", Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton("Cancelar", null)
                .show();
    }

    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }
}
