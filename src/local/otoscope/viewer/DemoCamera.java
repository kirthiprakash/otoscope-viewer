package local.otoscope.viewer;

import android.graphics.*;
import java.io.ByteArrayOutputStream;
import java.net.*;
import java.util.Arrays;

/** Localhost-only fake camera for exercising the same UDP receiver as hardware. */
final class DemoCamera implements Runnable {
    private final DatagramSocket socket;
    private volatile boolean running = true;
    DemoCamera() throws Exception { socket = new DatagramSocket(7080, InetAddress.getByName("127.0.0.1")); socket.setSoTimeout(100); }
    void stop() { running = false; socket.close(); }
    static void putInt(byte[] b, int at, int n) { for (int i = 0; i < 4; i++) b[at+i] = (byte) (n >>> (8*i)); }
    @Override public void run() {
        Bitmap image = Bitmap.createBitmap(640, 480, Bitmap.Config.RGB_565);
        Canvas canvas = new Canvas(image); Paint paint = new Paint(3);
        InetAddress client = null; int clientPort = 0, id = 0;
        try {
            byte[] cmd = new byte[32]; DatagramPacket request = new DatagramPacket(cmd, cmd.length);
            while (running) {
                try {
                    request.setLength(cmd.length); socket.receive(request);
                    if (request.getLength() == 2 && cmd[0] == 0x20) {
                        if (cmd[1] == 0x46) { client = request.getAddress(); clientPort = request.getPort(); }
                        if (cmd[1] == 0x37) client = null;
                    }
                } catch (SocketTimeoutException ignored) { }
                if (client == null) continue;
                canvas.drawColor(Color.rgb(13, 26, 40));
                paint.setColor(Color.rgb(70, 210, 185));
                canvas.drawCircle(320 + (float)Math.sin(id * .15) * 95, 210, 90, paint);
                paint.setColor(Color.WHITE); paint.setTextSize(30);
                canvas.drawText("DEMO CAMERA", 195, 370, paint);
                paint.setTextSize(20); canvas.drawText("Local simulation • frame " + id, 175, 410, paint);
                ByteArrayOutputStream out = new ByteArrayOutputStream(); image.compress(Bitmap.CompressFormat.JPEG, 80, out);
                byte[] jpeg = out.toByteArray(), framed = Arrays.copyOf(jpeg, jpeg.length + 5);
                putInt(framed, framed.length - 4, jpeg.length);
                int chunk = 1100, count = (framed.length + chunk - 1) / chunk;
                for (int i = 0; i < count && running; i++) {
                    int offset = i * chunk, size = Math.min(chunk, framed.length - offset);
                    byte[] p = new byte[28 + size]; p[0] = 0x55; p[1] = (byte)0xaa; p[2] = (byte)id;
                    p[3] = (byte)(i == count - 1 ? 1 : 0); p[4] = (byte)count; putInt(p, 8, p.length);
                    System.arraycopy(framed, offset, p, 28, size);
                    socket.send(new DatagramPacket(p, p.length, client, clientPort));
                }
                id = (id + 1) & 255;
            }
        } catch (Exception ignored) { } finally { socket.close(); image.recycle(); }
    }
}
