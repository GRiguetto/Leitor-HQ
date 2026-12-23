package hq.android;

import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Matrix;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.SparseIntArray;
import android.view.GestureDetector;
import android.view.HapticFeedbackConstants;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import androidx.recyclerview.widget.RecyclerView;
import androidx.viewpager2.widget.ViewPager2;

import com.github.chrisbanes.photoview.PhotoView;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import hq.core.Comic;
import hq.core.Library;
import hq.core.PageCache;
import hq.core.Spreads;

/**
 * Leitor. A página só vira com TOQUE nas laterais (o deslizar fica livre para mover o zoom).
 * ViewPager2 faz o efeito de virar, PhotoView faz o zoom por pinça.
 */
public class ReaderActivity extends AppCompatActivity {
    static final String EXTRA_ID = "id";

    private Settings cfg;
    private String sigAtStart;
    private Comic comic;
    private List<File> pages;
    private boolean[] wide;
    private List<int[]> spreads = new ArrayList<>();
    private int cur = 0;
    private boolean twoPage, rtl;
    private int effect;

    private FrameLayout root;
    private TextView loadingText;
    private ViewPager2 pager;
    private SpreadAdapter adapter;
    private LinearLayout topBar, bottomBar;
    private TextView titleText, pageText;
    private SeekBar seek;
    private Button starBtn, twoBtn, rtlBtn;
    private boolean uiVisible;
    private boolean navigatingNext;
    /** Quando o leitor voltou para a tela (para somar o tempo de leitura). */
    private long resumedAt;
    private boolean endHintShown;
    /** Rotação manual por página (só nesta leitura). */
    private final SparseIntArray rot = new SparseIntArray();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable saver = () -> HqApp.IO.submit(() -> HqApp.library.save());

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        cfg = new Settings(this);
        sigAtStart = cfg.signature();
        if (cfg.keepOn()) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        if (Build.VERSION.SDK_INT >= 28) {
            WindowManager.LayoutParams lp = getWindow().getAttributes();
            lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            getWindow().setAttributes(lp);
        }
        float br = cfg.brightness();
        if (br >= 0f) {
            WindowManager.LayoutParams lpb = getWindow().getAttributes();
            lpb.screenBrightness = br;
            getWindow().setAttributes(lpb);
        }
        switch (cfg.orientation()) {
            case 1: setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT); break;
            case 2: setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE); break;
            default: setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED);
        }
        comic = HqApp.library.get(getIntent().getStringExtra(EXTRA_ID));
        if (comic == null) { finish(); return; }
        twoPage = cfg.autoTwo() ? isLandscape() : cfg.twoPage();
        rtl = cfg.rtl();
        effect = cfg.effect();

        root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);
        setContentView(root);

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER);
        box.addView(new ProgressBar(this));
        loadingText = new TextView(this);
        loadingText.setTextColor(Color.WHITE);
        loadingText.setText("Abrindo…");
        loadingText.setPadding(0, dp(12), 0, 0);
        box.addView(loadingText);
        root.addView(box, new FrameLayout.LayoutParams(-1, -1));

        HqApp.IO.submit(this::prepare);
    }

    private void prepare() {
        try {
            List<File> p = PageCache.prepare(comic.file(), comic.id, HqApp.pagesDir, cfg.cacheBytes(),
                    (d, t) -> runOnUiThread(() -> loadingText.setText("Descompactando " + d + " / " + t)));
            boolean[] w = new boolean[p.size()];
            for (int i = 0; i < w.length; i++) w[i] = Img.isWide(p.get(i));
            runOnUiThread(() -> start(p, w));
        } catch (Throwable e) {
            final String msg = e.getMessage();
            runOnUiThread(() -> {
                Toast.makeText(this, "Não consegui abrir: " + msg, Toast.LENGTH_LONG).show();
                finish();
            });
        }
    }

    private void start(List<File> p, boolean[] w) {
        if (isFinishing() || isDestroyed()) return;
        pages = p;
        wide = w;
        comic.pageCount = p.size();
        root.removeAllViews();

        pager = new ViewPager2(this);
        pager.setOffscreenPageLimit(1);
        // Deslizar fica DESLIGADO: assim a pinça e o arrastar do zoom nunca são roubados pelo ViewPager2.
        pager.setUserInputEnabled(cfg.swipe());
        adapter = new SpreadAdapter();
        pager.setAdapter(adapter);
        root.addView(pager, new FrameLayout.LayoutParams(-1, -1));
        buildBars();
        applyDirection();
        applyTransformer();
        pager.registerOnPageChangeCallback(new ViewPager2.OnPageChangeCallback() {
            @Override public void onPageSelected(int position) { onSpreadSelected(position); }
        });
        int start = comic.read && comic.lastPage >= p.size() - 1 ? 0 : comic.lastPage;
        rebuildSpreads(start);
        setUi(false);
        Toast.makeText(this, "Toque no centro para abrir o menu", Toast.LENGTH_SHORT).show();
    }

    @Override
    protected void onResume() {
        super.onResume();
        resumedAt = SystemClock.elapsedRealtime();
        if (cfg == null || comic == null) return;
        // Voltou da tela de configurações: aplica o que mudou.
        if (!cfg.signature().equals(sigAtStart)) { recreate(); return; }
        if (pager == null) return;
        boolean wantTwo = cfg.autoTwo() ? isLandscape() : cfg.twoPage();
        boolean changed = twoPage != wantTwo || rtl != cfg.rtl();
        twoPage = wantTwo;
        rtl = cfg.rtl();
        effect = cfg.effect();
        refreshLabels();
        applyDirection();
        applyTransformer();
        if (changed) rebuildSpreads(currentPage());
    }

    private boolean isLandscape() {
        return getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
    }

    /** Girou o celular: com "duas páginas automático", deitado = duas páginas, em pé = uma. */
    @Override
    public void onConfigurationChanged(@NonNull Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        if (pager == null || !cfg.autoTwo()) return;
        boolean land = newConfig.orientation == Configuration.ORIENTATION_LANDSCAPE;
        if (land != twoPage) {
            twoPage = land;
            refreshLabels();
            rebuildSpreads(currentPage());
        }
    }

    // ------------------------------------------------------------------ barras

    private Button smallButton(String text, View.OnClickListener l) {
        Button bt = new Button(this);
        bt.setText(text);
        bt.setAllCaps(false);
        bt.setTextSize(12);
        bt.setMinWidth(0);
        bt.setMinimumWidth(0);
        bt.setPadding(dp(12), 0, dp(12), 0);
        bt.setOnClickListener(l);
        return bt;
    }

    private void buildBars() {
        topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setBackgroundColor(Color.parseColor("#DD111114"));
        topBar.setPadding(dp(8), dp(6), dp(12), dp(6));
        Button back = smallButton("←", v -> finish());
        titleText = new TextView(this);
        titleText.setText(comic.title);
        titleText.setTextColor(Color.WHITE);
        titleText.setTypeface(Typeface.DEFAULT_BOLD);
        titleText.setSingleLine(true);
        titleText.setEllipsize(android.text.TextUtils.TruncateAt.END);
        titleText.setPadding(dp(8), 0, dp(8), 0);
        pageText = new TextView(this);
        pageText.setTextColor(Color.WHITE);
        topBar.addView(back);
        topBar.addView(titleText, new LinearLayout.LayoutParams(0, -2, 1f));
        topBar.addView(pageText);
        root.addView(topBar, new FrameLayout.LayoutParams(-1, -2, Gravity.TOP));

        bottomBar = new LinearLayout(this);
        bottomBar.setOrientation(LinearLayout.VERTICAL);
        bottomBar.setBackgroundColor(Color.parseColor("#DD111114"));
        bottomBar.setPadding(dp(8), dp(6), dp(8), dp(8));

        seek = new SeekBar(this);
        seek.setMax(Math.max(1, pages.size() - 1));
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int progress, boolean fromUser) {
                if (fromUser) pageText.setText((progress + 1) + " / " + pages.size());
            }
            @Override public void onStartTrackingTouch(SeekBar s) {}
            @Override public void onStopTrackingTouch(SeekBar s) { goToPage(s.getProgress()); }
        });
        bottomBar.addView(seek, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        twoBtn = smallButton("", v -> {
            twoPage = !twoPage;
            cfg.p.edit().putBoolean("two", twoPage).apply();
            refreshLabels();
            rebuildSpreads(currentPage());
        });
        rtlBtn = smallButton("", v -> {
            rtl = !rtl;
            cfg.p.edit().putBoolean("rtl", rtl).apply();
            applyDirection();
            applyTransformer();
            refreshLabels();
            rebuildSpreads(currentPage());
        });
        Button fxBtn = smallButton("Efeito", v -> pickEffect());
        starBtn = smallButton("", v -> toggleBookmark());
        Button marksBtn = smallButton("Marcadores", v -> showBookmarks());
        Button rotBtn = smallButton("Girar", v -> rotatePage());
        Button coverBtn = smallButton("Capa", v -> useAsCover());
        Button cfgBtn = smallButton("Config.", v -> startActivity(new Intent(this, SettingsActivity.class)));
        row.addView(twoBtn);
        row.addView(rtlBtn);
        row.addView(fxBtn);
        row.addView(starBtn);
        row.addView(marksBtn);
        row.addView(rotBtn);
        row.addView(coverBtn);
        row.addView(cfgBtn);
        HorizontalScrollView hsv = new HorizontalScrollView(this);
        hsv.setHorizontalScrollBarEnabled(false);
        hsv.addView(row);
        bottomBar.addView(hsv, new LinearLayout.LayoutParams(-1, -2));
        root.addView(bottomBar, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));
        refreshLabels();
    }

    private void refreshLabels() {
        if (twoBtn == null) return;
        twoBtn.setText(twoPage ? "Duas págs ✓" : "Duas págs");
        rtlBtn.setText(rtl ? "Mangá ✓" : "Mangá");
    }

    private void setUi(boolean show) {
        uiVisible = show;
        topBar.setVisibility(show ? View.VISIBLE : View.GONE);
        bottomBar.setVisibility(show ? View.VISIBLE : View.GONE);
        WindowInsetsControllerCompat c = WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView());
        if (show || !cfg.immersive()) {
            c.show(WindowInsetsCompat.Type.systemBars());
        } else {
            c.setSystemBarsBehavior(WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            c.hide(WindowInsetsCompat.Type.systemBars());
        }
    }

    // --------------------------------------------------------------- navegação

    private void applyDirection() {
        int d = rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR;
        pager.setLayoutDirection(d);
        seek.setLayoutDirection(d);
    }

    private void rebuildSpreads(int page) {
        spreads = Spreads.build(pages.size(), wide, twoPage, cfg.coverAlone());
        adapter.notifyDataSetChanged();
        int idx = Spreads.indexOfPage(spreads, page);
        pager.setCurrentItem(idx, false);
        onSpreadSelected(idx);
    }

    private int currentPage() {
        return spreads.isEmpty() ? 0 : spreads.get(Math.min(cur, spreads.size() - 1))[0];
    }

    private void goToPage(int page) {
        int idx = Spreads.indexOfPage(spreads, page);
        pager.setCurrentItem(idx, Math.abs(idx - pager.getCurrentItem()) <= 1);
    }

    /** +1 = próxima (ordem de leitura), -1 = anterior. */
    private void turn(int delta) {
        int t = pager.getCurrentItem() + delta;
        if (delta > 0 && t >= spreads.size()) { // tentou avançar depois da última página
            onEndReached();
            return;
        }
        if (t >= 0 && t < spreads.size()) {
            if (cfg.haptic()) root.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            pager.setCurrentItem(t, true);
        }
    }

    /** A próxima edição da coleção (ou null), conforme as configurações. */
    private Comic findNextEdition() {
        return Library.nextInCollection(HqApp.library.all(), comic, cfg.nextSkipRead(), c -> c.file().isFile());
    }

    /** Passou da última página: abre a próxima edição (direto ou perguntando), se houver. */
    private void onEndReached() {
        if (navigatingNext || cfg.nextEdition() == 2) return;
        final Comic next = findNextEdition();
        if (next == null) return;
        if (cfg.nextEdition() == 1) {
            new AlertDialog.Builder(this)
                    .setTitle("Abrir a próxima edição?")
                    .setMessage(next.title)
                    .setPositiveButton("Abrir", (d, w) -> openNextEdition(next))
                    .setNegativeButton("Ficar aqui", null)
                    .show();
        } else {
            openNextEdition(next);
        }
    }

    private void openNextEdition(Comic next) {
        if (navigatingNext) return;
        navigatingNext = true;
        comic.read = true;
        HqApp.IO.submit(() -> HqApp.library.save());
        Intent i = new Intent(this, ReaderActivity.class);
        i.putExtra(EXTRA_ID, next.id);
        startActivity(i);
        finish(); // voltar leva para a biblioteca, não para a edição anterior
    }

    /** Na última tela, avisa uma vez que dá para abrir a próxima edição. */
    private void showEndHint() {
        if (endHintShown || cfg.nextEdition() == 2) return;
        endHintShown = true;
        Comic next = findNextEdition();
        Toast.makeText(this, next != null ? "Fim. Avance de novo para abrir: " + next.title : "Fim da coleção",
                Toast.LENGTH_LONG).show();
    }

    /** Toque longo (parado) numa página, conforme as configurações. */
    private void onLongPress() {
        if (cfg.haptic()) root.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        if (cfg.longPress() == 1) toggleBookmark();
        else if (cfg.longPress() == 2) setUi(!uiVisible);
    }

    /** Gira a página atual em 90° (vale só nesta leitura). */
    private void rotatePage() {
        if (cur < 0 || cur >= spreads.size()) return;
        int key = spreads.get(cur)[0];
        rot.put(key, (rot.get(key) + 90) % 360);
        adapter.notifyItemChanged(cur);
    }

    /** A página na tela (a primeira, no modo duas páginas) vira a capa do quadrinho. */
    private void useAsCover() {
        if (cur < 0 || cur >= spreads.size()) return;
        final int page = spreads.get(cur)[0];
        final File src = pages.get(page);
        HqApp.IO.submit(() -> {
            boolean ok = false;
            try {
                byte[] data = java.nio.file.Files.readAllBytes(src.toPath());
                ok = Img.saveThumb(data, new File(HqApp.coversDir, comic.id + ".jpg"));
            } catch (Throwable ignored) {}
            if (ok) {
                comic.hasCover = true;
                HqApp.library.save();
            }
            final boolean done = ok;
            runOnUiThread(() -> Toast.makeText(this,
                    done ? "Página " + (page + 1) + " agora é a capa" : "Não consegui usar esta página como capa",
                    Toast.LENGTH_SHORT).show());
        });
    }

    /** Filtro de cor escolhido nas configurações (null = normal). */
    private ColorFilter toneFilter() {
        switch (cfg.tone()) {
            case 1: // sépia
                return new ColorMatrixColorFilter(new float[]{
                        0.393f, 0.769f, 0.189f, 0, 0,
                        0.349f, 0.686f, 0.168f, 0, 0,
                        0.272f, 0.534f, 0.131f, 0, 0,
                        0, 0, 0, 1, 0});
            case 2: { // cinza
                ColorMatrix cm = new ColorMatrix();
                cm.setSaturation(0f);
                return new ColorMatrixColorFilter(cm);
            }
            case 3: // luz amarelada: menos azul e um pouco menos de verde
                return new ColorMatrixColorFilter(new float[]{
                        1, 0, 0, 0, 0,
                        0, 0.92f, 0, 0, 0,
                        0, 0, 0.72f, 0, 0,
                        0, 0, 0, 1, 0});
            default:
                return null;
        }
    }

    /** Toque simples numa página: laterais viram a página, o meio abre/fecha o menu. */
    private void onTap(PageFrame f, float x) {
        int w = f.getWidth();
        if (w <= 0) return;
        float frac = x / w;
        float zone = cfg.zoneFraction();
        boolean left = frac < zone;
        boolean right = frac > 1f - zone;
        if (!left && !right) { setUi(!uiVisible); return; }
        if (!cfg.tapWhenZoomed() && f.photo.getScale() > f.photo.getMinimumScale() + 0.02f) return;
        boolean rightIsNext = !rtl;
        if (cfg.invertTap()) rightIsNext = !rightIsNext;
        turn(right == rightIsNext ? 1 : -1);
    }

    private void onSpreadSelected(int pos) {
        if (pos < 0 || pos >= spreads.size()) return;
        cur = pos;
        int[] sp = spreads.get(pos);
        comic.lastPage = sp[0];
        comic.lastOpenedAt = System.currentTimeMillis();
        if (sp[sp.length - 1] >= pages.size() - 1) comic.read = true; // chegou na última página
        handler.removeCallbacks(saver);
        handler.postDelayed(saver, 800);

        String t = sp.length == 2 ? (sp[0] + 1) + "–" + (sp[1] + 1) : String.valueOf(sp[0] + 1);
        pageText.setText(t + " / " + pages.size());
        seek.setProgress(sp[0]);
        starBtn.setText(isBookmarked(sp) ? "★ Salva" : "☆ Salvar página");
        if (pos == spreads.size() - 1 && pos > 0) showEndHint();
    }

    // -------------------------------------------------------------- marcadores

    private boolean isBookmarked(int[] sp) {
        for (int p : sp) if (comic.isBookmarked(p)) return true;
        return false;
    }

    private void toggleBookmark() {
        int[] sp = spreads.get(cur);
        if (isBookmarked(sp)) {
            for (int p : sp) if (comic.isBookmarked(p)) comic.toggleBookmark(p);
            Toast.makeText(this, "Marcador removido", Toast.LENGTH_SHORT).show();
        } else {
            comic.toggleBookmark(sp[0]);
            Toast.makeText(this, "Página " + (sp[0] + 1) + " salva", Toast.LENGTH_SHORT).show();
        }
        HqApp.IO.submit(() -> HqApp.library.save());
        onSpreadSelected(cur);
    }

    private void showBookmarks() {
        if (comic.bookmarks == null || comic.bookmarks.isEmpty()) {
            Toast.makeText(this, "Nenhuma página salva ainda", Toast.LENGTH_SHORT).show();
            return;
        }
        final List<Integer> marks = new ArrayList<>(comic.bookmarks);
        String[] items = new String[marks.size()];
        for (int i = 0; i < items.length; i++) items[i] = "Página " + (marks.get(i) + 1);
        new AlertDialog.Builder(this)
                .setTitle("Páginas salvas")
                .setItems(items, (d, which) -> goToPage(marks.get(which)))
                .show();
    }

    // ------------------------------------------------------------------ efeito

    private void pickEffect() {
        new AlertDialog.Builder(this)
                .setTitle("Efeito ao virar página")
                .setSingleChoiceItems(Settings.EFFECTS, effect, (d, which) -> {
                    effect = which;
                    cfg.p.edit().putInt("fx", which).apply();
                    applyTransformer();
                    d.dismiss();
                })
                .show();
    }

    private void applyTransformer() {
        final float dir = rtl ? -1f : 1f; // no modo mangá a próxima página fica à esquerda
        switch (effect) {
            case 1: // desvanecer
                pager.setPageTransformer((page, pos) -> {
                    page.setTranslationX(-pos * page.getWidth() * dir);
                    page.setAlpha(Math.max(0f, 1f - Math.abs(pos)));
                });
                break;
            case 2: // profundidade
                pager.setPageTransformer((page, pos) -> {
                    if (pos <= 0f || pos > 1f) {
                        page.setAlpha(pos < -1f || pos > 1f ? 0f : 1f);
                        page.setTranslationX(0f);
                        page.setScaleX(1f);
                        page.setScaleY(1f);
                    } else {
                        float s = 0.75f + 0.25f * (1f - Math.abs(pos));
                        page.setAlpha(1f - pos);
                        page.setTranslationX(-pos * page.getWidth() * dir);
                        page.setScaleX(s);
                        page.setScaleY(s);
                    }
                });
                break;
            case 3: // cubo 3D
                pager.setPageTransformer((page, pos) -> {
                    boolean physLeft = pos * dir < 0f;
                    page.setPivotX(physLeft ? page.getWidth() : 0f);
                    page.setPivotY(page.getHeight() * 0.5f);
                    page.setRotationY(90f * pos * dir);
                });
                break;
            case 4: // nenhum: troca seca
                pager.setPageTransformer((page, pos) -> {
                    page.setTranslationX(-pos * page.getWidth() * dir);
                    page.setAlpha(Math.abs(pos) < 0.5f ? 1f : 0f);
                });
                break;
            default: // deslizar (padrão do ViewPager2)
                pager.setPageTransformer(null);
                resetPages();
        }
        if (effect != 0) resetPages();
    }

    /** Limpa restos de transformações anteriores nas páginas visíveis. */
    private void resetPages() {
        RecyclerView rv = (RecyclerView) pager.getChildAt(0);
        if (rv == null) return;
        for (int i = 0; i < rv.getChildCount(); i++) {
            View v = rv.getChildAt(i);
            v.setTranslationX(0f);
            v.setAlpha(1f);
            v.setScaleX(1f);
            v.setScaleY(1f);
            v.setRotationY(0f);
        }
    }

    // ----------------------------------------------------------------- adapter

    private Bitmap render(int[] sp, boolean isRtl, int rotation) {
        Bitmap b;
        if (sp.length == 1) {
            b = Img.decode(pages.get(sp[0]), cfg.maxSide());
        } else {
            List<File> fs = new ArrayList<>();
            for (int p : sp) fs.add(pages.get(p));
            if (isRtl) Collections.reverse(fs);
            b = Img.spread(fs, cfg.spreadHeight());
        }
        if (b != null && rotation != 0) {
            Matrix m = new Matrix();
            m.postRotate(rotation);
            Bitmap r = Bitmap.createBitmap(b, 0, 0, b.getWidth(), b.getHeight(), m, true);
            if (r != b) b.recycle();
            b = r;
        }
        return b;
    }

    /**
     * Página com zoom (PhotoView) + detector de toque próprio.
     * O toque é reconhecido na hora (sem esperar o "toque duplo"), a não ser que o toque duplo esteja ligado.
     */
    private final class PageFrame extends FrameLayout {
        final PhotoView photo;
        private final int slop;
        private float downX, downY;
        private long downTime;
        private boolean moved, multi, tracking;
        private Runnable pending;
        private Runnable longRun;
        private boolean longFired;
        private long lastTapTime;

        PageFrame(Context c) {
            super(c);
            slop = ViewConfiguration.get(c).getScaledTouchSlop() * 2; // tolerante a dedo tremendo
            photo = new PhotoView(c);
            photo.setBackgroundColor(Color.BLACK);
            float max = cfg.maxZoom();
            photo.setScaleLevels(1f, Math.min(2.5f, max * 0.6f), max);
            photo.setAllowParentInterceptOnEdge(false);
            ColorFilter tone = toneFilter();
            if (tone != null) photo.setColorFilter(tone);
            if (!cfg.doubleTapZoom()) {
                photo.setOnDoubleTapListener(new GestureDetector.SimpleOnGestureListener() {
                    @Override public boolean onDoubleTap(MotionEvent e) { return true; } // não dá zoom
                });
            }
            addView(photo, new FrameLayout.LayoutParams(-1, -1));
        }

        @Override
        public boolean dispatchTouchEvent(MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downX = e.getX();
                    downY = e.getY();
                    downTime = e.getEventTime();
                    moved = false;
                    multi = false;
                    tracking = true;
                    longFired = false;
                    cancelLong();
                    if (cfg.longPress() != 0) {
                        longRun = () -> {
                            if (tracking && !multi && !moved) { longFired = true; onLongPress(); }
                        };
                        postDelayed(longRun, ViewConfiguration.getLongPressTimeout());
                    }
                    break;
                case MotionEvent.ACTION_POINTER_DOWN:
                    multi = true; // pinça: nunca conta como toque
                    cancelLong();
                    break;
                case MotionEvent.ACTION_MOVE:
                    if (tracking && (Math.abs(e.getX() - downX) > slop || Math.abs(e.getY() - downY) > slop)) {
                        moved = true;
                        cancelLong();
                    }
                    break;
                case MotionEvent.ACTION_CANCEL:
                    tracking = false;
                    cancelLong();
                    break;
                case MotionEvent.ACTION_UP:
                    cancelLong();
                    if (tracking && !multi && !moved && !longFired
                            && e.getEventTime() - downTime < ViewConfiguration.getLongPressTimeout()) {
                        handleTap(e.getX());
                    }
                    tracking = false;
                    break;
                default:
                    break;
            }
            return super.dispatchTouchEvent(e);
        }

        private void cancelLong() {
            if (longRun != null) { removeCallbacks(longRun); longRun = null; }
        }

        private void handleTap(final float x) {
            if (!cfg.doubleTapZoom()) { onTap(this, x); return; }
            long now = SystemClock.uptimeMillis();
            int window = ViewConfiguration.getDoubleTapTimeout();
            if (pending != null && now - lastTapTime <= window) { // segundo toque: o PhotoView dá o zoom
                removeCallbacks(pending);
                pending = null;
                return;
            }
            lastTapTime = now;
            pending = () -> { pending = null; onTap(PageFrame.this, x); };
            postDelayed(pending, window);
        }
    }

    private static final class VH extends RecyclerView.ViewHolder {
        final PageFrame frame;
        int[] token;
        VH(PageFrame f) { super(f); this.frame = f; }
    }

    private final class SpreadAdapter extends RecyclerView.Adapter<VH> {
        @NonNull @Override
        public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            PageFrame f = new PageFrame(parent.getContext());
            f.setLayoutParams(new ViewGroup.LayoutParams(-1, -1));
            return new VH(f);
        }

        @Override
        public void onBindViewHolder(@NonNull VH h, int position) {
            h.frame.photo.setImageDrawable(null);
            final int[] sp = spreads.get(position);
            h.token = sp;
            final boolean r = rtl;
            final int rotation = rot.get(sp[0]);
            HqApp.IO.submit(() -> {
                Bitmap bmp = null;
                try { bmp = render(sp, r, rotation); } catch (Throwable ignored) {}
                final Bitmap result = bmp;
                runOnUiThread(() -> {
                    if (h.token == sp && !isDestroyed() && result != null) h.frame.photo.setImageBitmap(result);
                });
            });
        }

        @Override public int getItemCount() { return spreads.size(); }
    }

    // ------------------------------------------------------- teclas de volume

    private boolean isVolumeKey(int keyCode) {
        return keyCode == KeyEvent.KEYCODE_VOLUME_DOWN || keyCode == KeyEvent.KEYCODE_VOLUME_UP;
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (pager != null && cfg.volumeKeys() && isVolumeKey(keyCode)) {
            turn(keyCode == KeyEvent.KEYCODE_VOLUME_DOWN ? 1 : -1);
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }

    @Override
    public boolean onKeyUp(int keyCode, KeyEvent event) {
        if (pager != null && cfg.volumeKeys() && isVolumeKey(keyCode)) return true;
        return super.onKeyUp(keyCode, event);
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (comic != null && resumedAt > 0) { // soma o tempo desta leitura (no máximo 3 h por vez)
            comic.readSeconds += Math.min((SystemClock.elapsedRealtime() - resumedAt) / 1000, 3 * 3600);
            resumedAt = 0;
        }
        handler.removeCallbacks(saver);
        if (comic != null) HqApp.IO.submit(() -> HqApp.library.save());
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }
}
