package hq.android;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.Settings;
import android.util.LruCache;
import android.view.Gravity;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.SearchView;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.io.File;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

import hq.core.Comic;
import hq.core.ComicArchive;
import hq.core.Library;

/** Biblioteca: continuar lendo, grade de capas, busca, filtros, coleções, lido/não lido, backup. */
public class MainActivity extends AppCompatActivity {
    private static final String ALL_COLLECTIONS = "Todas as coleções";
    private static final int REQ_STORAGE = 7;
    private static final String BACKUP_NAME = "LeitorHQ-backup.json";

    private final List<Comic> shown = new ArrayList<>();
    private Library.Filter filter = Library.Filter.ALL;
    private Library.Sort sort = Library.Sort.TITLE;
    private String collection = null;
    private String query = "";
    private boolean updatingSpinners;
    /** Ação que espera a permissão de arquivos (escanear, exportar, importar). */
    private Runnable pendingAfterAccess;
    private List<String> collItems = new ArrayList<>();

    private RecyclerView rv;
    private GridLayoutManager grid;
    private ComicAdapter adapter;
    private TextView status, empty;
    private ProgressBar busy;
    private Spinner filterSpinner, collSpinner;
    private LinearLayout recentBar, recentRow;
    private int span, colWidth;

    private final LruCache<String, Bitmap> thumbs = new LruCache<String, Bitmap>(24 * 1024 * 1024) {
        @Override protected int sizeOf(String key, Bitmap b) { return b.getByteCount(); }
    };

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        computeColumns();

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);

        LinearLayout filters = new LinearLayout(this);
        filters.setOrientation(LinearLayout.HORIZONTAL);
        filters.setPadding(dp(8), dp(4), dp(8), 0);
        filterSpinner = new Spinner(this);
        ArrayAdapter<Library.Filter> fa = new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, Library.Filter.values());
        filterSpinner.setAdapter(fa);
        filterSpinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> p, View v, int pos, long id) {
                Library.Filter f = Library.Filter.values()[pos];
                if (updatingSpinners || f == filter) return;
                filter = f;
                refresh();
            }
            @Override public void onNothingSelected(AdapterView<?> p) {}
        });
        collSpinner = new Spinner(this);
        collSpinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> p, View v, int pos, long id) {
                if (updatingSpinners || pos < 0 || pos >= collItems.size()) return;
                String c = pos == 0 ? null : collItems.get(pos);
                if (Objects.equals(c, collection)) return;
                collection = c;
                refresh();
            }
            @Override public void onNothingSelected(AdapterView<?> p) {}
        });
        filters.addView(filterSpinner, new LinearLayout.LayoutParams(0, -2, 1f));
        filters.addView(collSpinner, new LinearLayout.LayoutParams(0, -2, 1.3f));
        root.addView(filters, new LinearLayout.LayoutParams(-1, -2));

        busy = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        busy.setIndeterminate(true);
        busy.setVisibility(View.GONE);
        root.addView(busy, new LinearLayout.LayoutParams(-1, dp(4)));

        status = new TextView(this);
        status.setTextSize(12);
        status.setTextColor(Color.parseColor("#9A9BA3"));
        status.setPadding(dp(12), dp(2), dp(12), dp(4));
        root.addView(status, new LinearLayout.LayoutParams(-1, -2));

        // "Continuar lendo": faixa horizontal com os quadrinhos começados
        recentBar = new LinearLayout(this);
        recentBar.setOrientation(LinearLayout.VERTICAL);
        recentBar.setPadding(dp(12), dp(4), dp(12), dp(6));
        TextView recentTitle = new TextView(this);
        recentTitle.setText("Continuar lendo");
        recentTitle.setTextSize(14);
        recentTitle.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        recentBar.addView(recentTitle);
        HorizontalScrollView hsv = new HorizontalScrollView(this);
        hsv.setHorizontalScrollBarEnabled(false);
        recentRow = new LinearLayout(this);
        recentRow.setOrientation(LinearLayout.HORIZONTAL);
        hsv.addView(recentRow);
        recentBar.addView(hsv, new LinearLayout.LayoutParams(-1, -2));
        recentBar.setVisibility(View.GONE);
        root.addView(recentBar, new LinearLayout.LayoutParams(-1, -2));

        FrameLayout body = new FrameLayout(this);
        rv = new RecyclerView(this);
        grid = new GridLayoutManager(this, span);
        rv.setLayoutManager(grid);
        rv.setPadding(dp(4), dp(4), dp(4), dp(4));
        rv.setClipToPadding(false);
        adapter = new ComicAdapter();
        rv.setAdapter(adapter);
        body.addView(rv, new FrameLayout.LayoutParams(-1, -1));

        empty = new TextView(this);
        empty.setText("Nenhum quadrinho ainda.\n\nToque aqui para procurar .cbr e .cbz no aparelho.");
        empty.setTextSize(16);
        empty.setGravity(Gravity.CENTER);
        empty.setTextColor(Color.parseColor("#9A9BA3"));
        empty.setPadding(dp(32), dp(32), dp(32), dp(32));
        empty.setOnClickListener(v -> startScan());
        body.addView(empty, new FrameLayout.LayoutParams(-1, -1));
        root.addView(body, new LinearLayout.LayoutParams(-1, 0, 1f));

        setContentView(root);
        refresh();
        indexPending();
    }

    private void computeColumns() {
        int screenW = getResources().getDisplayMetrics().widthPixels;
        int c = new hq.android.Settings(this).columns();
        span = c > 0 ? c : Math.max(2, Math.round(screenW / (float) dp(130)));
        colWidth = (screenW - dp(8)) / span - dp(12);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (pendingAfterAccess != null && hasAccess()) {
            Runnable r = pendingAfterAccess;
            pendingAfterAccess = null;
            r.run();
        }
        computeColumns();
        grid.setSpanCount(span);
        thumbs.evictAll(); // capas podem ter mudado
        refresh();         // atualiza progresso/lido ao voltar do leitor ou das configurações
    }

    // -------------------------------------------------------------------- menu

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        MenuItem s = menu.add(0, 1, 0, "Buscar");
        s.setIcon(android.R.drawable.ic_menu_search);
        s.setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS | MenuItem.SHOW_AS_ACTION_COLLAPSE_ACTION_VIEW);
        SearchView sv = new SearchView(this);
        sv.setQueryHint("Título ou coleção…");
        sv.setOnQueryTextListener(new SearchView.OnQueryTextListener() {
            @Override public boolean onQueryTextSubmit(String q) { return true; }
            @Override public boolean onQueryTextChange(String q) { query = q == null ? "" : q; refresh(); return true; }
        });
        s.setActionView(sv);
        String[] names = {"Escanear dispositivo", "Ordenar por…", "Configurações", "Exportar biblioteca", "Importar biblioteca"};
        for (int i = 0; i < names.length; i++) {
            MenuItem it = menu.add(0, 2 + i, 1 + i, names[i]);
            it.setShowAsAction(MenuItem.SHOW_AS_ACTION_NEVER);
        }
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(@NonNull MenuItem item) {
        switch (item.getItemId()) {
            case 2: startScan(); return true;
            case 3: pickSort(); return true;
            case 4: startActivity(new Intent(this, SettingsActivity.class)); return true;
            case 5: exportLibrary(); return true;
            case 6: importLibrary(); return true;
            default: return super.onOptionsItemSelected(item);
        }
    }

    private void pickSort() {
        Library.Sort[] all = Library.Sort.values();
        String[] names = new String[all.length];
        for (int i = 0; i < all.length; i++) names[i] = all[i].label;
        new AlertDialog.Builder(this)
                .setTitle("Ordenar por")
                .setSingleChoiceItems(names, sort.ordinal(), (d, which) -> {
                    sort = all[which];
                    d.dismiss();
                    refresh();
                })
                .show();
    }

    // ------------------------------------------------------------------- lista

    private void refresh() {
        List<Comic> all = HqApp.library.all();

        List<String> items = new ArrayList<>();
        items.add(ALL_COLLECTIONS);
        items.addAll(HqApp.library.collections());
        if (collection != null && !items.contains(collection)) collection = null;
        updatingSpinners = true;
        if (!items.equals(collItems)) {
            collItems = items;
            collSpinner.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, collItems));
        }
        collSpinner.setSelection(collection == null ? 0 : collItems.indexOf(collection), false);
        filterSpinner.setSelection(filter.ordinal(), false);
        updatingSpinners = false;

        shown.clear();
        shown.addAll(Library.query(all, filter, collection, query, sort));
        adapter.notifyDataSetChanged();
        empty.setVisibility(all.isEmpty() ? View.VISIBLE : View.GONE);
        long read = 0;
        for (Comic c : all) if (c.read) read++;
        status.setText(shown.size() + " de " + all.size() + " quadrinhos  ·  " + read + " lidos");
        refreshRecent(all);
    }

    /** A faixa "Continuar lendo" só aparece na visão geral (sem filtro, coleção ou busca). */
    private void refreshRecent(List<Comic> all) {
        recentRow.removeAllViews();
        boolean general = filter == Library.Filter.ALL && collection == null && query.trim().isEmpty();
        List<Comic> recent = general ? Library.recent(all, 12) : new ArrayList<Comic>();
        for (Comic c : recent) recentRow.addView(recentCard(c));
        recentBar.setVisibility(recent.isEmpty() ? View.GONE : View.VISIBLE);
    }

    private View recentCard(final Comic c) {
        int w = dp(92);
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(w, -2);
        lp.setMargins(0, dp(4), dp(10), 0);
        card.setLayoutParams(lp);

        FrameLayout cover = new FrameLayout(this);
        cover.setBackgroundColor(Color.parseColor("#34353B"));
        ImageView img = new ImageView(this);
        img.setScaleType(ImageView.ScaleType.CENTER_CROP);
        cover.addView(img, new FrameLayout.LayoutParams(-1, -1));
        ProgressBar bar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        bar.setProgress(c.progressPercent());
        cover.addView(bar, new FrameLayout.LayoutParams(-1, dp(4), Gravity.BOTTOM));
        card.addView(cover, new LinearLayout.LayoutParams(w, (int) (w * 1.5f)));

        TextView title = new TextView(this);
        title.setText(c.title);
        title.setTextSize(11);
        title.setTextColor(Color.parseColor("#ECECF1"));
        title.setMaxLines(2);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        title.setPadding(0, dp(3), 0, 0);
        card.addView(title, new LinearLayout.LayoutParams(-1, -2));

        loadThumb(c, img, null);
        card.setOnClickListener(v -> open(c));
        card.setOnLongClickListener(v -> { showActions(c); return true; });
        return card;
    }

    /** Põe a capa na imagem (do cache de memória ou do arquivo). */
    private void loadThumb(final Comic c, final ImageView img, final View placeholder) {
        img.setImageBitmap(null);
        img.setTag(c.id);
        if (placeholder != null) placeholder.setVisibility(View.VISIBLE);
        Bitmap cached = thumbs.get(c.id);
        if (cached != null) {
            img.setImageBitmap(cached);
            if (placeholder != null) placeholder.setVisibility(View.GONE);
            return;
        }
        if (!c.hasCover) return;
        final File cf = new File(HqApp.coversDir, c.id + ".jpg");
        HqApp.IO.submit(() -> {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inPreferredConfig = Bitmap.Config.RGB_565;
            Bitmap t = BitmapFactory.decodeFile(cf.getPath(), o);
            if (t == null) return;
            thumbs.put(c.id, t);
            runOnUiThread(() -> {
                if (c.id.equals(img.getTag())) {
                    img.setImageBitmap(t);
                    if (placeholder != null) placeholder.setVisibility(View.GONE);
                }
            });
        });
    }

    private void open(Comic c) {
        if (!c.file().isFile()) {
            Toast.makeText(this, "O arquivo não existe mais. Escaneie de novo.", Toast.LENGTH_LONG).show();
            return;
        }
        Intent i = new Intent(this, ReaderActivity.class);
        i.putExtra(ReaderActivity.EXTRA_ID, c.id);
        startActivity(i);
    }

    private void saveAndRefresh() {
        HqApp.IO.submit(() -> HqApp.library.save());
        refresh();
    }

    private void showActions(final Comic c) {
        final List<String> labels = new ArrayList<>();
        final List<Runnable> acts = new ArrayList<>();
        labels.add(c.read ? "Marcar como não lido" : "Marcar como lido");
        acts.add(() -> { c.markRead(!c.read); saveAndRefresh(); });
        labels.add(c.favorite ? "Tirar dos favoritos" : "Adicionar aos favoritos");
        acts.add(() -> { c.favorite = !c.favorite; saveAndRefresh(); });
        labels.add(c.readLater ? "Tirar de “Ler depois”" : "Adicionar a “Ler depois”");
        acts.add(() -> { c.readLater = !c.readLater; saveAndRefresh(); });
        labels.add("Renomear…");
        acts.add(() -> askText("Renomear", c.title, s -> { c.title = s; saveAndRefresh(); }));
        labels.add("Mudar coleção…");
        acts.add(() -> askText("Coleção", c.collection, s -> { c.collection = s; saveAndRefresh(); }));
        labels.add("Marcar a coleção inteira como lida");
        acts.add(() -> {
            for (Comic o : HqApp.library.all()) if (Objects.equals(o.collection, c.collection)) o.markRead(true);
            saveAndRefresh();
        });
        labels.add("Remover da biblioteca (não apaga o arquivo)");
        acts.add(() -> { HqApp.library.remove(c.id); saveAndRefresh(); });

        new AlertDialog.Builder(this)
                .setTitle(c.title)
                .setItems(labels.toArray(new String[0]), (d, which) -> acts.get(which).run())
                .show();
    }

    private interface TextCallback { void onText(String s); }

    private void askText(String title, String initial, final TextCallback cb) {
        final EditText et = new EditText(this);
        et.setText(initial);
        et.setSelectAllOnFocus(true);
        new AlertDialog.Builder(this)
                .setTitle(title)
                .setView(et)
                .setPositiveButton("Salvar", (d, w) -> {
                    String s = et.getText().toString().trim();
                    if (!s.isEmpty()) cb.onText(s);
                })
                .setNegativeButton("Cancelar", null)
                .show();
    }

    // ------------------------------------------------------------ permissão/scan

    private boolean hasAccess() {
        if (Build.VERSION.SDK_INT >= 30) return Environment.isExternalStorageManager();
        return checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
                && checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED;
    }

    private void requestAccess(Runnable after) {
        pendingAfterAccess = after;
        if (Build.VERSION.SDK_INT >= 30) {
            new AlertDialog.Builder(this)
                    .setTitle("Permissão necessária")
                    .setMessage("Para achar seus quadrinhos e salvar backups, o app precisa de acesso a todos os arquivos. "
                            + "Na próxima tela, ative “Permitir acesso para gerenciar todos os arquivos” e volte.")
                    .setPositiveButton("Abrir configuração", (d, w) -> {
                        try {
                            startActivity(new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                                    Uri.parse("package:" + getPackageName())));
                        } catch (Exception e) {
                            startActivity(new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION));
                        }
                    })
                    .setNegativeButton("Cancelar", (d, w) -> pendingAfterAccess = null)
                    .show();
        } else {
            requestPermissions(new String[]{Manifest.permission.READ_EXTERNAL_STORAGE,
                    Manifest.permission.WRITE_EXTERNAL_STORAGE}, REQ_STORAGE);
        }
    }

    @Override
    public void onRequestPermissionsResult(int code, @NonNull String[] perms, @NonNull int[] results) {
        super.onRequestPermissionsResult(code, perms, results);
        Runnable r = pendingAfterAccess;
        pendingAfterAccess = null;
        if (code == REQ_STORAGE && r != null && hasAccess()) r.run();
    }

    private List<File> storageRoots() {
        Set<File> roots = new LinkedHashSet<>();
        roots.add(Environment.getExternalStorageDirectory());
        File[] dirs = getExternalFilesDirs(null);
        if (dirs != null) {
            for (File d : dirs) {
                if (d == null) continue;
                String p = d.getAbsolutePath();
                int i = p.indexOf("/Android/");
                if (i > 0) roots.add(new File(p.substring(0, i))); // cartão SD
            }
        }
        return new ArrayList<>(roots);
    }

    private void startScan() {
        if (!hasAccess()) { requestAccess(this::startScan); return; }
        busy.setVisibility(View.VISIBLE);
        status.setText("Procurando quadrinhos…");
        final List<File> roots = storageRoots();
        HqApp.IO.submit(() -> {
            int added = HqApp.library.scan(roots, (n, dir) -> {
                if (n % 20 == 0) runOnUiThread(() -> status.setText("Procurando… " + n + " encontrados"));
            });
            runOnUiThread(() -> {
                busy.setVisibility(View.GONE);
                refresh();
                Toast.makeText(this, added + " novos quadrinhos", Toast.LENGTH_SHORT).show();
                indexPending();
            });
        });
    }

    // ----------------------------------------------------------- backup / troca

    private File backupFile() {
        return new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), BACKUP_NAME);
    }

    private void exportLibrary() {
        if (!hasAccess()) { requestAccess(this::exportLibrary); return; }
        final File f = backupFile();
        HqApp.IO.submit(() -> {
            String msg;
            try {
                HqApp.library.exportTo(f);
                msg = "Backup salvo em Download/" + BACKUP_NAME;
            } catch (Exception e) {
                msg = "Não consegui exportar: " + e.getMessage();
            }
            final String m = msg;
            runOnUiThread(() -> Toast.makeText(this, m, Toast.LENGTH_LONG).show());
        });
    }

    private void importLibrary() {
        if (!hasAccess()) { requestAccess(this::importLibrary); return; }
        final File f = backupFile();
        if (!f.isFile()) {
            Toast.makeText(this, "Coloque o arquivo " + BACKUP_NAME + " na pasta Download e tente de novo.",
                    Toast.LENGTH_LONG).show();
            return;
        }
        HqApp.IO.submit(() -> {
            String msg;
            try {
                Library.ImportResult r = HqApp.library.importFrom(f);
                msg = r.updated + " com progresso atualizado, " + r.added + " adicionado(s), "
                        + r.skipped + " ignorado(s) (arquivo não existe neste aparelho)";
            } catch (Exception e) {
                msg = "Não consegui importar: " + e.getMessage();
            }
            final String m = msg;
            runOnUiThread(() -> {
                refresh();
                indexPending();
                new AlertDialog.Builder(this).setTitle("Importação").setMessage(m)
                        .setPositiveButton("OK", null).show();
            });
        });
    }

    /** Conta páginas e gera capas em segundo plano. */
    private void indexPending() {
        final List<Comic> todo = new ArrayList<>();
        for (Comic c : HqApp.library.all()) if (c.pageCount == 0) todo.add(c);
        if (todo.isEmpty()) return;
        final int total = todo.size();
        busy.setVisibility(View.VISIBLE);
        HqApp.INDEX.submit(() -> {
            int done = 0;
            for (Comic c : todo) {
                done++;
                if (c.pageCount != 0) continue;
                try {
                    ComicArchive.Info info = ComicArchive.inspect(c.file());
                    c.pageCount = info.pageCount > 0 ? info.pageCount : -1;
                    if (info.cover != null && Img.saveThumb(info.cover, new File(HqApp.coversDir, c.id + ".jpg"))) {
                        c.hasCover = true;
                    }
                } catch (Throwable e) {
                    c.pageCount = -1;
                }
                if (done % 10 == 0) {
                    final int d = done;
                    HqApp.library.save();
                    runOnUiThread(() -> {
                        status.setText("Indexando " + d + " / " + total);
                        adapter.notifyDataSetChanged();
                    });
                }
            }
            HqApp.library.save();
            runOnUiThread(() -> { busy.setVisibility(View.GONE); refresh(); });
        });
    }

    // ----------------------------------------------------------------- adapter

    private static final class Holder extends RecyclerView.ViewHolder {
        Comic comic;
        FrameLayout cover;
        ImageView img;
        TextView placeholder, badge, star, later, title, sub;
        ProgressBar bar;
        Holder(View v) { super(v); }
    }

    private final class ComicAdapter extends RecyclerView.Adapter<Holder> {
        @NonNull @Override
        public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            LinearLayout card = new LinearLayout(parent.getContext());
            card.setOrientation(LinearLayout.VERTICAL);
            card.setPadding(dp(6), dp(6), dp(6), dp(8));
            card.setLayoutParams(new RecyclerView.LayoutParams(-1, -2));
            Holder h = new Holder(card);

            h.cover = new FrameLayout(card.getContext());
            h.cover.setBackgroundColor(Color.parseColor("#34353B"));
            h.img = new ImageView(card.getContext());
            h.img.setScaleType(ImageView.ScaleType.CENTER_CROP);
            h.cover.addView(h.img, new FrameLayout.LayoutParams(-1, -1));

            h.placeholder = new TextView(card.getContext());
            h.placeholder.setGravity(Gravity.CENTER);
            h.placeholder.setTextColor(Color.parseColor("#8A8B93"));
            h.placeholder.setTextSize(12);
            h.placeholder.setPadding(dp(8), dp(8), dp(8), dp(8));
            h.cover.addView(h.placeholder, new FrameLayout.LayoutParams(-1, -1));

            h.badge = new TextView(card.getContext());
            h.badge.setText("✓");
            h.badge.setTextColor(Color.WHITE);
            h.badge.setTextSize(13);
            h.badge.setGravity(Gravity.CENTER);
            GradientDrawable bg = new GradientDrawable();
            bg.setShape(GradientDrawable.OVAL);
            bg.setColor(Color.parseColor("#2E9E5B"));
            h.badge.setBackground(bg);
            FrameLayout.LayoutParams bl = new FrameLayout.LayoutParams(dp(24), dp(24), Gravity.TOP | Gravity.END);
            bl.setMargins(0, dp(6), dp(6), 0);
            h.cover.addView(h.badge, bl);

            h.star = new TextView(card.getContext());
            h.star.setText("★");
            h.star.setTextColor(Color.parseColor("#E5A00D"));
            h.star.setTextSize(20);
            h.star.setShadowLayer(4f, 0f, 0f, Color.BLACK);
            FrameLayout.LayoutParams sl = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.START);
            sl.setMargins(dp(6), dp(2), 0, 0);
            h.cover.addView(h.star, sl);

            h.later = new TextView(card.getContext());
            h.later.setText("DEPOIS");
            h.later.setTextColor(Color.WHITE);
            h.later.setTextSize(10);
            h.later.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
            h.later.setPadding(dp(6), dp(1), dp(6), dp(1));
            GradientDrawable lbg = new GradientDrawable();
            lbg.setCornerRadius(dp(8));
            lbg.setColor(Color.parseColor("#7C4DFF"));
            h.later.setBackground(lbg);
            FrameLayout.LayoutParams ll = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.START);
            ll.setMargins(dp(6), 0, 0, dp(10));
            h.cover.addView(h.later, ll);

            h.bar = new ProgressBar(card.getContext(), null, android.R.attr.progressBarStyleHorizontal);
            h.cover.addView(h.bar, new FrameLayout.LayoutParams(-1, dp(4), Gravity.BOTTOM));

            card.addView(h.cover, new LinearLayout.LayoutParams(-1, (int) (colWidth * 1.5f)));

            h.title = new TextView(card.getContext());
            h.title.setTextSize(12);
            h.title.setTextColor(Color.parseColor("#ECECF1"));
            h.title.setMaxLines(2);
            h.title.setEllipsize(android.text.TextUtils.TruncateAt.END);
            h.title.setPadding(0, dp(4), 0, 0);
            card.addView(h.title, new LinearLayout.LayoutParams(-1, -2));

            h.sub = new TextView(card.getContext());
            h.sub.setTextSize(11);
            h.sub.setTextColor(Color.parseColor("#9A9BA3"));
            card.addView(h.sub, new LinearLayout.LayoutParams(-1, -2));

            card.setOnClickListener(v -> { if (h.comic != null) open(h.comic); });
            card.setOnLongClickListener(v -> { if (h.comic != null) showActions(h.comic); return true; });
            return h;
        }

        @Override
        public void onBindViewHolder(@NonNull Holder h, int position) {
            final Comic c = shown.get(position);
            h.comic = c;
            h.title.setText(c.title);
            h.placeholder.setText(c.title);
            h.badge.setVisibility(c.read ? View.VISIBLE : View.GONE);
            h.star.setVisibility(c.favorite ? View.VISIBLE : View.GONE);
            h.later.setVisibility(c.readLater ? View.VISIBLE : View.GONE);
            boolean reading = c.status() == Comic.Status.READING;
            h.bar.setVisibility(reading ? View.VISIBLE : View.GONE);
            h.bar.setProgress(c.progressPercent());
            String pages;
            if (c.pageCount > 0) {
                pages = reading ? (c.lastPage + 1) + " / " + c.pageCount + " págs" : c.pageCount + " págs";
            } else if (c.pageCount < 0) {
                pages = "⚠ ilegível";
            } else {
                pages = "indexando…";
            }
            h.sub.setText(pages + " · " + c.status().label);

            ViewGroup.LayoutParams lp = h.cover.getLayoutParams();
            lp.height = (int) (colWidth * 1.5f);
            h.cover.setLayoutParams(lp);

            loadThumb(c, h.img, h.placeholder);
        }

        @Override public int getItemCount() { return shown.size(); }
    }

    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }
}
