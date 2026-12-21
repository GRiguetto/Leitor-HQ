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
import android.widget.FrameLayout;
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

/** Biblioteca: grade de capas, busca, filtros, coleções, lido/não lido, favoritos. */
public class MainActivity extends AppCompatActivity {
    private static final String ALL_COLLECTIONS = "Todas as coleções";
    private static final int REQ_STORAGE = 7;

    private final List<Comic> shown = new ArrayList<>();
    private Library.Filter filter = Library.Filter.ALL;
    private Library.Sort sort = Library.Sort.TITLE;
    private String collection = null;
    private String query = "";
    private boolean pendingScan, updatingSpinners;
    private List<String> collItems = new ArrayList<>();

    private RecyclerView rv;
    private ComicAdapter adapter;
    private TextView status, empty;
    private ProgressBar busy;
    private Spinner filterSpinner, collSpinner;
    private int span, colWidth;

    private final LruCache<String, Bitmap> thumbs = new LruCache<String, Bitmap>(24 * 1024 * 1024) {
        @Override protected int sizeOf(String key, Bitmap b) { return b.getByteCount(); }
    };

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        int screenW = getResources().getDisplayMetrics().widthPixels;
        span = Math.max(2, Math.round(screenW / (float) dp(130)));
        colWidth = (screenW - dp(8)) / span - dp(12);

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

        FrameLayout body = new FrameLayout(this);
        rv = new RecyclerView(this);
        rv.setLayoutManager(new GridLayoutManager(this, span));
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

    @Override
    protected void onResume() {
        super.onResume();
        if (pendingScan && hasAccess()) {
            pendingScan = false;
            startScan();
        }
        refresh(); // atualiza progresso/lido ao voltar do leitor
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
        MenuItem scan = menu.add(0, 2, 1, "Escanear dispositivo");
        scan.setShowAsAction(MenuItem.SHOW_AS_ACTION_NEVER);
        MenuItem order = menu.add(0, 3, 2, "Ordenar por…");
        order.setShowAsAction(MenuItem.SHOW_AS_ACTION_NEVER);
        MenuItem cfg = menu.add(0, 4, 3, "Configurações");
        cfg.setShowAsAction(MenuItem.SHOW_AS_ACTION_NEVER);
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(@NonNull MenuItem item) {
        switch (item.getItemId()) {
            case 2: startScan(); return true;
            case 3: pickSort(); return true;
            case 4: startActivity(new Intent(this, SettingsActivity.class)); return true;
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

    private void showActions(Comic c) {
        String[] items = {
                c.read ? "Marcar como não lido" : "Marcar como lido",
                c.favorite ? "Tirar dos favoritos" : "Adicionar aos favoritos",
                "Mudar coleção…",
                "Marcar a coleção inteira como lida",
                "Remover da biblioteca (não apaga o arquivo)"
        };
        new AlertDialog.Builder(this)
                .setTitle(c.title)
                .setItems(items, (d, which) -> {
                    switch (which) {
                        case 0: c.markRead(!c.read); break;
                        case 1: c.favorite = !c.favorite; break;
                        case 2: askCollection(c); return;
                        case 3:
                            for (Comic o : HqApp.library.all())
                                if (Objects.equals(o.collection, c.collection)) o.markRead(true);
                            break;
                        default: HqApp.library.remove(c.id);
                    }
                    HqApp.IO.submit(() -> HqApp.library.save());
                    refresh();
                })
                .show();
    }

    private void askCollection(Comic c) {
        final android.widget.EditText et = new android.widget.EditText(this);
        et.setText(c.collection);
        et.setSelectAllOnFocus(true);
        new AlertDialog.Builder(this)
                .setTitle("Coleção")
                .setView(et)
                .setPositiveButton("Salvar", (d, w) -> {
                    String s = et.getText().toString().trim();
                    if (!s.isEmpty()) {
                        c.collection = s;
                        HqApp.IO.submit(() -> HqApp.library.save());
                        refresh();
                    }
                })
                .setNegativeButton("Cancelar", null)
                .show();
    }

    // ------------------------------------------------------------ permissão/scan

    private boolean hasAccess() {
        if (Build.VERSION.SDK_INT >= 30) return Environment.isExternalStorageManager();
        return checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED;
    }

    private void requestAccess() {
        pendingScan = true;
        if (Build.VERSION.SDK_INT >= 30) {
            new AlertDialog.Builder(this)
                    .setTitle("Permissão necessária")
                    .setMessage("Para achar seus quadrinhos, o app precisa de acesso a todos os arquivos. "
                            + "Na próxima tela, ative “Permitir acesso para gerenciar todos os arquivos” e volte.")
                    .setPositiveButton("Abrir configuração", (d, w) -> {
                        try {
                            startActivity(new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                                    Uri.parse("package:" + getPackageName())));
                        } catch (Exception e) {
                            startActivity(new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION));
                        }
                    })
                    .setNegativeButton("Cancelar", (d, w) -> pendingScan = false)
                    .show();
        } else {
            requestPermissions(new String[]{Manifest.permission.READ_EXTERNAL_STORAGE}, REQ_STORAGE);
        }
    }

    @Override
    public void onRequestPermissionsResult(int code, @NonNull String[] perms, @NonNull int[] results) {
        super.onRequestPermissionsResult(code, perms, results);
        if (code == REQ_STORAGE && results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED) {
            pendingScan = false;
            startScan();
        } else {
            pendingScan = false;
        }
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
        if (!hasAccess()) { requestAccess(); return; }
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
        TextView placeholder, badge, star, title, sub;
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

            h.img.setImageBitmap(null);
            h.img.setTag(c.id);
            h.placeholder.setVisibility(View.VISIBLE);
            Bitmap cached = thumbs.get(c.id);
            if (cached != null) {
                h.img.setImageBitmap(cached);
                h.placeholder.setVisibility(View.GONE);
            } else if (c.hasCover) {
                final File cf = new File(HqApp.coversDir, c.id + ".jpg");
                HqApp.IO.submit(() -> {
                    BitmapFactory.Options o = new BitmapFactory.Options();
                    o.inPreferredConfig = Bitmap.Config.RGB_565;
                    Bitmap t = BitmapFactory.decodeFile(cf.getPath(), o);
                    if (t == null) return;
                    thumbs.put(c.id, t);
                    runOnUiThread(() -> {
                        if (c.id.equals(h.img.getTag())) {
                            h.img.setImageBitmap(t);
                            h.placeholder.setVisibility(View.GONE);
                        }
                    });
                });
            }
        }

        @Override public int getItemCount() { return shown.size(); }
    }

    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }
}
