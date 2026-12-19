package ge.shizo.curtaintetris;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;

/**
 * Packet format of the Symphony curtain light, reverse engineered from a
 * Bluetooth HCI snoop log of the original app.
 *
 * GATT: service 0xFFFF, write characteristic 0xFF01 (write without response),
 * notify characteristic 0xFF02.
 *
 * Every write is a "frame":
 *   single : 00 SEQ 80 00 LEN16 CHUNKLEN BODY...
 *   multi  : 40 SEQ 00 00 LEN16 CHUNKLEN CHUNK...   (first fragment)
 *            40 SEQ 00 nn CHUNKLEN CHUNK...         (middle fragments)
 *            40 SEQ 80 nn CHUNKLEN CHUNK...         (last fragment)
 * where LEN16 = body.length - 1 (big endian) and CHUNKLEN = bytes in this fragment.
 *
 * Bodies:
 *   0a e2 06 H/2 S V mask[50]   paint the pixels set in the mask with an HSV colour
 *   0a e2 0e [800 bytes]        full frame (2 bytes per pixel, format of colours unknown;
 *                               all zero = clear the display)
 *   0a 10 ...                   time sync
 *   0a ea 81 8a 8b 59           handshake / status request
 *
 * Pixel index inside the mask = column * 20 + row, bit order MSB first.
 */
public final class Protocol {
    public static final int W = 20;
    public static final int H = 20;
    public static final int PIXELS = W * H;

    private int seq = 0;

    public synchronized int nextSeq() {
        int s = seq;
        seq = (seq + 1) & 0xFF;
        return s;
    }

    public synchronized void setSeq(int s) {
        seq = s & 0xFF;
    }

    /** Splits a body into one or more frames. maxFrag is the largest frame size (255 in the original app). */
    public List<byte[]> frames(byte[] body, int maxFrag) {
        int s = nextSeq();
        List<byte[]> out = new ArrayList<>();
        int total = body.length;
        int firstCap = maxFrag - 7;
        int otherCap = maxFrag - 5;
        if (firstCap < 1 || otherCap < 1) {
            throw new IllegalArgumentException("maxFrag too small");
        }
        if (total <= firstCap && total <= 255) {
            byte[] f = new byte[7 + total];
            f[0] = 0x00;
            f[1] = (byte) s;
            f[2] = (byte) 0x80;
            f[3] = 0x00;
            f[4] = (byte) ((total - 1) >> 8);
            f[5] = (byte) (total - 1);
            f[6] = (byte) total;
            System.arraycopy(body, 0, f, 7, total);
            out.add(f);
            return out;
        }
        int off = 0;
        int idx = 0;
        while (off < total) {
            boolean first = idx == 0;
            int cap = first ? firstCap : otherCap;
            if (cap > 255) cap = 255;
            int n = Math.min(cap, total - off);
            boolean last = off + n >= total;
            int hdr = first ? 7 : 5;
            byte[] f = new byte[hdr + n];
            f[0] = 0x40;
            f[1] = (byte) s;
            f[2] = (byte) (last ? 0x80 : 0x00);
            f[3] = (byte) idx;
            if (first) {
                f[4] = (byte) ((total - 1) >> 8);
                f[5] = (byte) (total - 1);
                f[6] = (byte) n;
            } else {
                f[4] = (byte) n;
            }
            System.arraycopy(body, off, f, hdr, n);
            out.add(f);
            off += n;
            idx++;
        }
        return out;
    }

    /** Paint every pixel flagged in px (index = column*20+row) with the given colour. */
    public static byte[] paintBody(int hue360, int sat100, int val100, boolean[] px) {
        byte[] b = new byte[6 + PIXELS / 8];
        b[0] = 0x0a;
        b[1] = (byte) 0xe2;
        b[2] = 0x06;
        b[3] = (byte) (hue360 / 2);
        b[4] = (byte) sat100;
        b[5] = (byte) val100;
        for (int i = 0; i < PIXELS; i++) {
            if (px[i]) {
                b[6 + i / 8] |= (byte) (0x80 >> (i % 8));
            }
        }
        return b;
    }

    /** Full frame, all black: this is what the original app sends when DIY mode is opened. */
    public static byte[] clearBody() {
        byte[] b = new byte[3 + PIXELS * 2];
        b[0] = 0x0a;
        b[1] = (byte) 0xe2;
        b[2] = 0x0e;
        return b;
    }

    public static byte[] handshakeBody() {
        return new byte[]{0x0a, (byte) 0xea, (byte) 0x81, (byte) 0x8a, (byte) 0x8b, 0x59};
    }

    /** dow: 0 = Sunday ... 6 = Saturday (Saturday = 6 was observed). */
    public static byte[] timeBody(int year, int month, int day, int hour, int min, int sec, int dow) {
        byte[] b = new byte[13];
        b[0] = 0x0a;
        b[1] = 0x10;
        b[2] = 20;
        b[3] = (byte) (year % 100);
        b[4] = (byte) month;
        b[5] = (byte) day;
        b[6] = (byte) hour;
        b[7] = (byte) min;
        b[8] = (byte) sec;
        b[9] = (byte) dow;
        b[10] = 0;
        int sum = 0;
        for (int i = 0; i <= 10; i++) sum += b[i] & 0xFF;
        sum += 3845; // constant derived from three captured samples
        b[11] = (byte) (sum >> 8);
        b[12] = (byte) sum;
        return b;
    }

    public static byte[] timeBodyNow() {
        Calendar c = Calendar.getInstance();
        return timeBody(c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH),
                c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE), c.get(Calendar.SECOND),
                c.get(Calendar.DAY_OF_WEEK) - 1);
    }
}
