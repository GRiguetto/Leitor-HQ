package hq.android;

import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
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
import hq.core.PageCache;
import hq.core.Spreads;

/** Leitor: ViewPager2 (virar página) + PhotoView (zoom), modo duas páginas, mangá, marcadores. */
public class ReaderActivity extends AppCompatActivity {
    static final String EXTRA_ID = "id";
    private static final String[] EFFECTS = {"Deslizar", "Desvanecer", "Profundidade", "Cubo 3D", "Nenhum"};

    private Comic comic;
    private List<File> pages;
    private boolean[] wide;
    private List<int[]> spreads = new ArrayList<>();
    private int cur = 0;
    private boolean twoPage, rtl;
    private int effect;
    private SharedPreferences prefs;

    private FrameLayout root;
    private TextView loadingText;
    private ViewPager2 pager;
    private SpreadAdapter adapter;
    private LinearLayout topBar, bottomBar;
    private TextView titleText, pageText;
    private SeekBar seek;
    private Button starBtn, twoBtn, rtlBtn;
    private boolean uiVisible;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable saver = () -> HqApp.IO.submit(() -> HqApp.library.save());

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        if (Build.VERSION.SDK_INT >= 28) {
            WindowManager.LayoutParams lp = getWindow().getAttributes();
            lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            getWindow().setAttributes(lp);
        }
        comic = HqApp.library.get(getIntent().getStringExtra(EXTRA_ID));
        if (comic == null) { finish(); return; }
        prefs = getSharedPreferences("reader", MODE_PRIVATE);
        twoPage = prefs.getBoolean("two", false);
        rtl = prefs.getBoolean("rtl", false);
        effect = Math.min(prefs.getInt("fx", 0), EFFECTS.length - 1);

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
            List<File> p = PageCache.prepare(comic.file(), comic.id, HqApp.pagesDir,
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
        twoBtn = smallButton("", v -> { twoPage = !twoPage; prefs.edit().putBoolean("two", twoPage).apply(); refreshLabels(); rebuildSpreads(currentPage()); });
        rtlBtn = smallButton("", v -> { rtl = !rtl; prefs.edit().putBoolean("rtl", rtl).apply(); applyDirection(); applyTransformer(); refreshLabels(); rebuildSpreads(currentPage()); });
        Button fxBtn = smallButton("Efeito", v -> pickEffect());
        starBtn = smallButton("", v -> toggleBookmark());
        Button marksBtn = smallButton("Marcadores", v -> showBookmarks());
        row.addView(twoBtn);
        row.addView(rtlBtn);
        row.addView(fxBtn);
        row.addView(starBtn);
        row.addView(marksBtn);
        HorizontalScrollView hsv = new HorizontalScrollView(this);
        hsv.setHorizontalScrollBarEnabled(false);
        hsv.addView(row);
        bottomBar.addView(hsv, new LinearLayout.LayoutParams(-1, -2));
        root.addView(bottomBar, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));
        refreshLabels();
    }

    private void refreshLabels() {
        twoBtn.setText(twoPage ? "Duas págs ✓" : "Duas págs");
        rtlBtn.setText(rtl ? "Mangá ✓" : "Mangá");
    }

    private void setUi(boolean show) {
        uiVisible = show;
        topBar.setVisibility(show ? View.VISIBLE : View.GONE);
        bottomBar.setVisibility(show ? View.VISIBLE : View.GONE);
        WindowInsetsControllerCompat c = WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView());
        if (show) {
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
        spreads = Spreads.build(pages.size(), wide, twoPage, true);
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
        if (t >= 0 && t < spreads.size()) pager.setCurrentItem(t, true);
    }

    private void onTap(float x, int width) {
        float f = width <= 0 ? 0.5f : x / width;
        if (f < 0.3f) turn(rtl ? 1 : -1);
        else if (f > 0.7f) turn(rtl ? -1 : 1);
        else setUi(!uiVisible);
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
                .setSingleChoiceItems(EFFECTS, effect, (d, which) -> {
                    effect = which;
                    prefs.edit().putInt("fx", which).apply();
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

    private Bitmap render(int[] sp, boolean isRtl) {
        if (sp.length == 1) return Img.decode(pages.get(sp[0]), 3000);
        List<File> fs = new ArrayList<>();
        for (int p : sp) fs.add(pages.get(p));
        if (isRtl) Collections.reverse(fs);
        return Img.spread(fs, 2200);
    }

    private static final class VH extends RecyclerView.ViewHolder {
        final PhotoView pv;
        int[] token;
        VH(PhotoView pv) { super(pv); this.pv = pv; }
    }

    private final class SpreadAdapter extends RecyclerView.Adapter<VH> {
        @NonNull @Override
        public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            PhotoView pv = new PhotoView(parent.getContext());
            pv.setLayoutParams(new ViewGroup.LayoutParams(-1, -1));
            pv.setBackgroundColor(Color.BLACK);
            pv.setMaximumScale(6f);
            pv.setOnViewTapListener((v, x, y) -> onTap(x, v.getWidth()));
            return new VH(pv);
        }

        @Override
        public void onBindViewHolder(@NonNull VH h, int position) {
            h.pv.setImageDrawable(null);
            final int[] sp = spreads.get(position);
            h.token = sp;
            final boolean r = rtl;
            HqApp.IO.submit(() -> {
                Bitmap bmp = null;
                try { bmp = render(sp, r); } catch (Throwable ignored) {}
                final Bitmap result = bmp;
                runOnUiThread(() -> {
                    if (h.token == sp && !isDestroyed()) {
                        if (result != null) h.pv.setImageBitmap(result);
                    }
                });
            });
        }

        @Override public int getItemCount() { return spreads.size(); }
    }

    // ------------------------------------------------------- teclas de volume

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (pager != null && (keyCode == KeyEvent.KEYCODE_VOLUME_DOWN || keyCode == KeyEvent.KEYCODE_VOLUME_UP)) {
            turn(keyCode == KeyEvent.KEYCODE_VOLUME_DOWN ? 1 : -1);
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }

    @Override
    public boolean onKeyUp(int keyCode, KeyEvent event) {
        if (pager != null && (keyCode == KeyEvent.KEYCODE_VOLUME_DOWN || keyCode == KeyEvent.KEYCODE_VOLUME_UP)) return true;
        return super.onKeyUp(keyCode, event);
    }

    @Override
    protected void onPause() {
        super.onPause();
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
