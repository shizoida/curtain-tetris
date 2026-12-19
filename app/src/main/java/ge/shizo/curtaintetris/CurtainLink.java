package ge.shizo.curtaintetris;

import android.annotation.SuppressLint;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothGatt;
import android.bluetooth.BluetoothGattCallback;
import android.bluetooth.BluetoothGattCharacteristic;
import android.bluetooth.BluetoothGattDescriptor;
import android.bluetooth.BluetoothGattService;
import android.bluetooth.BluetoothProfile;
import android.bluetooth.BluetoothStatusCodes;
import android.content.Context;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

/** BLE connection to the curtain plus a paced writer thread. */
@SuppressLint("MissingPermission")
public final class CurtainLink {
    public interface Listener {
        void onStatus(String text);

        void onReady();

        void onLost();
    }

    private static final UUID SVC = UUID.fromString("0000ffff-0000-1000-8000-00805f9b34fb");
    private static final UUID CH_WRITE = UUID.fromString("0000ff01-0000-1000-8000-00805f9b34fb");
    private static final UUID CH_NOTIFY = UUID.fromString("0000ff02-0000-1000-8000-00805f9b34fb");
    private static final UUID CCCD = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb");

    private final Context ctx;
    private final Listener listener;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Protocol proto = new Protocol();
    private final LinkedBlockingQueue<byte[]> queue = new LinkedBlockingQueue<>();
    private final Semaphore sem = new Semaphore(0);

    private BluetoothGatt gatt;
    private BluetoothGattCharacteristic writeCh;
    private volatile int mtu = 23;
    private volatile boolean ready;
    private boolean discovering;
    private Thread writer;

    public CurtainLink(Context ctx, Listener listener) {
        this.ctx = ctx.getApplicationContext();
        this.listener = listener;
    }

    public boolean isReady() {
        return ready;
    }

    public void connect(BluetoothDevice dev) {
        disconnect();
        status("Connecting to " + dev.getAddress() + " ...");
        discovering = false;
        gatt = dev.connectGatt(ctx, false, callback, BluetoothDevice.TRANSPORT_LE);
    }

    public void disconnect() {
        ready = false;
        if (writer != null) {
            writer.interrupt();
            writer = null;
        }
        queue.clear();
        if (gatt != null) {
            try {
                gatt.disconnect();
                gatt.close();
            } catch (Exception ignored) {
            }
            gatt = null;
        }
    }

    /** Queue a body; it is framed and written by the writer thread. */
    public void send(byte[] body) {
        if (!ready) return;
        queue.offer(body);
    }

    private void status(final String s) {
        main.post(new Runnable() {
            @Override
            public void run() {
                listener.onStatus(s);
            }
        });
    }

    private final BluetoothGattCallback callback = new BluetoothGattCallback() {
        @Override
        public void onConnectionStateChange(final BluetoothGatt g, int st, int newState) {
            if (newState == BluetoothProfile.STATE_CONNECTED) {
                status("Connected, negotiating ...");
                g.requestMtu(517);
                main.postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        startDiscovery(g);
                    }
                }, 2500);
            } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                ready = false;
                status("Disconnected (status " + st + ")");
                main.post(new Runnable() {
                    @Override
                    public void run() {
                        listener.onLost();
                    }
                });
                try {
                    g.close();
                } catch (Exception ignored) {
                }
            }
        }

        @Override
        public void onMtuChanged(BluetoothGatt g, int newMtu, int st) {
            mtu = newMtu;
            startDiscovery(g);
        }

        @Override
        public void onServicesDiscovered(BluetoothGatt g, int st) {
            BluetoothGattService svc = g.getService(SVC);
            if (svc == null) {
                StringBuilder sb = new StringBuilder("Service FFFF not found. Services:");
                List<BluetoothGattService> all = g.getServices();
                for (BluetoothGattService s : all) sb.append(' ').append(s.getUuid().toString().substring(4, 8));
                status(sb.toString());
                return;
            }
            writeCh = svc.getCharacteristic(CH_WRITE);
            BluetoothGattCharacteristic notify = svc.getCharacteristic(CH_NOTIFY);
            if (writeCh == null) {
                status("Characteristic FF01 not found");
                return;
            }
            if (notify != null) {
                g.setCharacteristicNotification(notify, true);
                BluetoothGattDescriptor d = notify.getDescriptor(CCCD);
                if (d != null) {
                    writeDescriptor(g, d);
                    return;
                }
            }
            becomeReady();
        }

        @Override
        public void onDescriptorWrite(BluetoothGatt g, BluetoothGattDescriptor d, int st) {
            becomeReady();
        }

        @Override
        public void onCharacteristicWrite(BluetoothGatt g, BluetoothGattCharacteristic c, int st) {
            sem.release();
        }
    };

    private synchronized void startDiscovery(BluetoothGatt g) {
        if (discovering) return;
        discovering = true;
        g.discoverServices();
    }

    @SuppressWarnings("deprecation")
    private void writeDescriptor(BluetoothGatt g, BluetoothGattDescriptor d) {
        if (Build.VERSION.SDK_INT >= 33) {
            g.writeDescriptor(d, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE);
        } else {
            d.setValue(BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE);
            g.writeDescriptor(d);
        }
    }

    private synchronized void becomeReady() {
        if (ready) return;
        ready = true;
        status("Ready (MTU " + mtu + ")");
        writer = new Thread(new Runnable() {
            @Override
            public void run() {
                writeLoop();
            }
        }, "curtain-writer");
        writer.setDaemon(true);
        writer.start();
        // same two messages the original app sends right after connecting
        queue.offer(Protocol.timeBodyNow());
        queue.offer(Protocol.handshakeBody());
        main.post(new Runnable() {
            @Override
            public void run() {
                listener.onReady();
            }
        });
    }

    private void writeLoop() {
        try {
            while (!Thread.currentThread().isInterrupted()) {
                byte[] body = queue.take();
                if (!ready || gatt == null || writeCh == null) continue;
                int maxFrag = Math.min(255, mtu - 3);
                for (byte[] f : proto.frames(body, maxFrag)) {
                    sem.drainPermits();
                    if (!rawWrite(f)) {
                        Thread.sleep(25);
                        continue;
                    }
                    sem.tryAcquire(150, TimeUnit.MILLISECONDS);
                }
            }
        } catch (InterruptedException ignored) {
        }
    }

    @SuppressWarnings("deprecation")
    private boolean rawWrite(byte[] v) {
        BluetoothGatt g = gatt;
        BluetoothGattCharacteristic c = writeCh;
        if (g == null || c == null) return false;
        if (Build.VERSION.SDK_INT >= 33) {
            return g.writeCharacteristic(c, v, BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE)
                    == BluetoothStatusCodes.SUCCESS;
        }
        c.setWriteType(BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE);
        c.setValue(v);
        return g.writeCharacteristic(c);
    }
}
