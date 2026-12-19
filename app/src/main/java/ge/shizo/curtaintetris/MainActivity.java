package ge.shizo.curtaintetris;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.AlertDialog;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothManager;
import android.bluetooth.le.BluetoothLeScanner;
import android.bluetooth.le.ScanCallback;
import android.bluetooth.le.ScanResult;
import android.bluetooth.le.ScanSettings;
import android.content.Context;
import android.content.DialogInterface;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.CompoundButton;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@SuppressLint("MissingPermission")
public class MainActivity extends Activity implements CurtainLink.Listener {
    private static final int W = Protocol.W;
    private static final int H = Protocol.H;
    private static final int SCALE = 2; // one game cell = 2x2 curtain pixels
    private static final int GC = W / SCALE;
    private static final int GR = H / SCALE;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final TetrisGame game = new TetrisGame(GC, GR);
    private final int[] sent = new int[W * H];
    private final int[][] view = new int[GR][GC];

    private CurtainLink link;
    private BoardView board;
    private TextView statusText;
    private SharedPreferences prefs;
    private boolean running;
    private boolean started;
    private boolean swapAxes;
    private boolean mirrorX;
    private boolean mirrorY;

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            if (!running || game.over) return;
            game.step();
            afterChange();
            handler.postDelayed(this, game.intervalMs());
        }
    };

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        prefs = getSharedPreferences("curtain", MODE_PRIVATE);
        swapAxes = prefs.getBoolean("swap", false);
        mirrorX = prefs.getBoolean("mx", false);
        mirrorY = prefs.getBoolean("my", false);
        link = new CurtainLink(this, this);
        buildUi();
        requestPerms();
    }

    @Override
    protected void onPause() {
        super.onPause();
        running = false;
        handler.removeCallbacks(tick);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        link.disconnect();
    }

    // ---------------------------------------------------------------- UI

    private Button button(String text, View.OnClickListener l) {
        Button bt = new Button(this);
        bt.setText(text);
        bt.setAllCaps(false);
        bt.setOnClickListener(l);
        return bt;
    }

    private LinearLayout row() {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        return r;
    }

    private LinearLayout.LayoutParams weight() {
        return new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
    }

    private void buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(12, 12, 12, 12);
        root.setBackgroundColor(0xFF101014);

        statusText = new TextView(this);
        statusText.setTextColor(0xFFFFFFFF);
        statusText.setText("Not connected");
        root.addView(statusText);

        LinearLayout r1 = row();
        r1.addView(button("Scan", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startScan();
            }
        }), weight());
        r1.addView(button("Reconnect", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                reconnect();
            }
        }), weight());
        r1.addView(button("Corners test", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                cornersTest();
            }
        }), weight());
        r1.addView(button("Clear", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                clearCurtain();
            }
        }), weight());
        root.addView(r1);

        LinearLayout r2 = row();
        r2.addView(check("Swap axes", swapAxes, new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton c, boolean on) {
                swapAxes = on;
                orientationChanged();
            }
        }), weight());
        r2.addView(check("Mirror X", mirrorX, new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton c, boolean on) {
                mirrorX = on;
                orientationChanged();
            }
        }), weight());
        r2.addView(check("Mirror Y", mirrorY, new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton c, boolean on) {
                mirrorY = on;
                orientationChanged();
            }
        }), weight());
        root.addView(r2);

        board = new BoardView(this, game);
        root.addView(board, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout r3 = row();
        Button left = new Button(this);
        left.setText("◀");
        Button rotate = new Button(this);
        rotate.setText("⟳");
        Button right = new Button(this);
        right.setText("▶");
        Button down = new Button(this);
        down.setText("▼");
        Button drop = new Button(this);
        drop.setText("⤓");
        repeat(left, new Runnable() {
            @Override
            public void run() {
                if (running) {
                    game.move(-1);
                    afterChange();
                }
            }
        }, 110);
        repeat(right, new Runnable() {
            @Override
            public void run() {
                if (running) {
                    game.move(1);
                    afterChange();
                }
            }
        }, 110);
        repeat(down, new Runnable() {
            @Override
            public void run() {
                if (running) {
                    game.softDrop();
                    afterChange();
                }
            }
        }, 70);
        rotate.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (running) {
                    game.rotate();
                    afterChange();
                }
            }
        });
        drop.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (running) {
                    game.hardDrop();
                    afterChange();
                }
            }
        });
        r3.addView(left, weight());
        r3.addView(rotate, weight());
        r3.addView(right, weight());
        r3.addView(down, weight());
        r3.addView(drop, weight());
        root.addView(r3);

        LinearLayout r4 = row();
        r4.addView(button("New game", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                newGame();
            }
        }), weight());
        r4.addView(button("Pause / Resume", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                togglePause();
            }
        }), weight());
        root.addView(r4);

        setContentView(root);
    }

    private CheckBox check(String text, boolean on, CompoundButton.OnCheckedChangeListener l) {
        CheckBox c = new CheckBox(this);
        c.setText(text);
        c.setTextColor(0xFFFFFFFF);
        c.setChecked(on);
        c.setOnCheckedChangeListener(l);
        return c;
    }

    @SuppressLint("ClickableViewAccessibility")
    private void repeat(Button b, final Runnable action, final int periodMs) {
        b.setOnTouchListener(new View.OnTouchListener() {
            private final Runnable again = new Runnable() {
                @Override
                public void run() {
                    action.run();
                    handler.postDelayed(this, periodMs);
                }
            };

            @Override
            public boolean onTouch(View v, MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        v.setPressed(true);
                        action.run();
                        handler.postDelayed(again, 250);
                        return true;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        v.setPressed(false);
                        handler.removeCallbacks(again);
                        return true;
                    default:
                        return true;
                }
            }
        });
    }

    // ---------------------------------------------------------------- permissions and scanning

    private void requestPerms() {
        List<String> need = new ArrayList<>();
        if (Build.VERSION.SDK_INT >= 31) {
            need.add(Manifest.permission.BLUETOOTH_SCAN);
            need.add(Manifest.permission.BLUETOOTH_CONNECT);
        } else {
            need.add(Manifest.permission.ACCESS_FINE_LOCATION);
        }
        List<String> missing = new ArrayList<>();
        for (String p : need) {
            if (checkSelfPermission(p) != PackageManager.PERMISSION_GRANTED) missing.add(p);
        }
        if (!missing.isEmpty()) requestPermissions(missing.toArray(new String[0]), 1);
    }

    private BluetoothAdapter adapter() {
        BluetoothManager bm = (BluetoothManager) getSystemService(Context.BLUETOOTH_SERVICE);
        return bm == null ? null : bm.getAdapter();
    }

    private void startScan() {
        BluetoothAdapter ad = adapter();
        if (ad == null || !ad.isEnabled()) {
            Toast.makeText(this, "Turn Bluetooth on", Toast.LENGTH_SHORT).show();
            return;
        }
        final BluetoothLeScanner sc = ad.getBluetoothLeScanner();
        if (sc == null) return;
        final Map<String, ScanResult> found = new LinkedHashMap<>();
        final ScanCallback cb = new ScanCallback() {
            @Override
            public void onScanResult(int type, ScanResult r) {
                found.put(r.getDevice().getAddress(), r);
            }
        };
        statusText.setText("Scanning 6 s ...");
        sc.startScan(null, new ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(), cb);
        handler.postDelayed(new Runnable() {
            @Override
            public void run() {
                try {
                    sc.stopScan(cb);
                } catch (Exception ignored) {
                }
                showPicker(new ArrayList<>(found.values()));
            }
        }, 6000);
    }

    private void showPicker(final List<ScanResult> results) {
        Collections.sort(results, new Comparator<ScanResult>() {
            @Override
            public int compare(ScanResult a, ScanResult b) {
                boolean an = a.getDevice().getName() != null;
                boolean bn = b.getDevice().getName() != null;
                if (an != bn) return an ? -1 : 1;
                return b.getRssi() - a.getRssi();
            }
        });
        if (results.isEmpty()) {
            statusText.setText("Nothing found");
            return;
        }
        int n = Math.min(results.size(), 30);
        final String[] labels = new String[n];
        for (int i = 0; i < n; i++) {
            ScanResult r = results.get(i);
            String name = r.getDevice().getName();
            labels[i] = (name == null ? "(no name)" : name) + "  " + r.getDevice().getAddress() + "  " + r.getRssi() + " dBm";
        }
        statusText.setText("Pick the curtain");
        new AlertDialog.Builder(this)
                .setTitle("Pick the curtain")
                .setItems(labels, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        BluetoothDevice dev = results.get(which).getDevice();
                        prefs.edit().putString("addr", dev.getAddress()).apply();
                        link.connect(dev);
                    }
                })
                .show();
    }

    private void reconnect() {
        String addr = prefs.getString("addr", null);
        BluetoothAdapter ad = adapter();
        if (addr == null || ad == null) {
            Toast.makeText(this, "Scan first", Toast.LENGTH_SHORT).show();
            return;
        }
        link.connect(ad.getRemoteDevice(addr));
    }

    // ---------------------------------------------------------------- CurtainLink.Listener

    @Override
    public void onStatus(String text) {
        statusText.setText(text);
    }

    @Override
    public void onReady() {
        resetCurtain();
    }

    @Override
    public void onLost() {
        Arrays.fill(sent, 0);
    }

    // ---------------------------------------------------------------- curtain drawing

    private static int idx(int cx, int cy) {
        return cx * H + cy;
    }

    /** Display pixel (column*20+row) -> index used in the BLE mask. */
    private int phys(int d) {
        int cx = d / H;
        int cy = d % H;
        if (mirrorX) cx = W - 1 - cx;
        if (mirrorY) cy = H - 1 - cy;
        return swapAxes ? cy * W + cx : cx * H + cy;
    }

    private void buildDesired(int[] want) {
        Arrays.fill(want, 0);
        game.snapshot(view);
        for (int fy = 0; fy < game.rows; fy++) {
            for (int fx = 0; fx < game.cols; fx++) {
                int c = game.over ? 5 : view[fy][fx];
                if (c == 0) continue;
                for (int dx = 0; dx < SCALE; dx++) {
                    for (int dy = 0; dy < SCALE; dy++) {
                        want[idx(fx * SCALE + dx, fy * SCALE + dy)] = c;
                    }
                }
            }
        }
    }

    private void push(boolean force) {
        int[] want = new int[W * H];
        buildDesired(want);
        boolean[][] masks = new boolean[Palette.COUNT][];
        for (int d = 0; d < W * H; d++) {
            if (force || want[d] != sent[d]) {
                int c = want[d];
                if (masks[c] == null) masks[c] = new boolean[W * H];
                masks[c][phys(d)] = true;
            }
        }
        System.arraycopy(want, 0, sent, 0, W * H);
        if (!link.isReady()) return;
        for (int c = 0; c < Palette.COUNT; c++) {
            if (masks[c] != null) {
                link.send(Protocol.paintBody(Palette.HUE[c], Palette.SAT[c], Palette.VAL[c], masks[c]));
            }
        }
    }

    private void resetCurtain() {
        if (link.isReady()) link.send(Protocol.clearBody());
        Arrays.fill(sent, 0);
        if (started) push(true);
    }

    private void clearCurtain() {
        started = false;
        running = false;
        handler.removeCallbacks(tick);
        if (link.isReady()) link.send(Protocol.clearBody());
        Arrays.fill(sent, 0);
    }

    private void orientationChanged() {
        prefs.edit().putBoolean("swap", swapAxes).putBoolean("mx", mirrorX).putBoolean("my", mirrorY).apply();
        resetCurtain();
    }

    private void paintOne(int cx, int cy, int hue, int sat, int val) {
        boolean[] m = new boolean[W * H];
        m[phys(idx(cx, cy))] = true;
        link.send(Protocol.paintBody(hue, sat, val, m));
    }

    /** red top-left, green top-right, blue bottom-left, white bottom-right */
    private void cornersTest() {
        if (!link.isReady()) {
            Toast.makeText(this, "Not connected", Toast.LENGTH_SHORT).show();
            return;
        }
        clearCurtain();
        paintOne(0, 0, 0, 100, 100);
        paintOne(W - 1, 0, 120, 100, 100);
        paintOne(0, H - 1, 240, 100, 100);
        paintOne(W - 1, H - 1, 0, 0, 100);
    }

    // ---------------------------------------------------------------- game

    private void newGame() {
        game.reset();
        started = true;
        running = true;
        resetCurtain();
        board.invalidate();
        handler.removeCallbacks(tick);
        handler.postDelayed(tick, game.intervalMs());
    }

    private void togglePause() {
        if (!started || game.over) return;
        running = !running;
        handler.removeCallbacks(tick);
        if (running) handler.postDelayed(tick, game.intervalMs());
    }

    private void afterChange() {
        push(game.lastCleared > 0);
        board.invalidate();
        if (game.over) {
            running = false;
            handler.removeCallbacks(tick);
        }
    }
}
