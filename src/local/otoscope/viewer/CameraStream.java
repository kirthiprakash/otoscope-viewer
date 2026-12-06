package local.otoscope.viewer;

import java.net.*;

public final class CameraStream implements Runnable {
    public interface Listener { void frame(byte[] jpeg); void status(String text); }
    public interface Binder { void bind(DatagramSocket socket) throws Exception; }
    private final InetAddress camera;
    private final int port;
    private final Binder binder;
    private final Listener listener;
    private volatile boolean running = true;
    public CameraStream(InetAddress camera, int port, Binder binder, Listener listener) {
        this.camera = camera; this.port = port; this.binder = binder; this.listener = listener;
    }
    public void stop() { running = false; }
    private void command(DatagramSocket socket, int action) throws Exception {
        byte[] bytes = {0x20, (byte) action};
        socket.send(new DatagramPacket(bytes, bytes.length, camera, port));
    }
    @Override public void run() {
        try (DatagramSocket socket = new DatagramSocket()) {
            if (binder != null) binder.bind(socket);
            socket.setSoTimeout(500);
            socket.setReceiveBufferSize(1024 * 1024);
            FrameAssembler assembler = new FrameAssembler();
            byte[] buffer = new byte[65507];
            DatagramPacket packet = new DatagramPacket(buffer, buffer.length);
            long start = System.nanoTime(), lastFrame = start, lastCommand = start;
            try {
                command(socket, 0x46);
                listener.status("Waiting for camera video…");
                while (running) {
                    try {
                        packet.setLength(buffer.length);
                        socket.receive(packet);
                        if (!packet.getAddress().equals(camera)) continue;
                        byte[] jpeg = assembler.accept(buffer, packet.getLength());
                        if (jpeg != null) { lastFrame = System.nanoTime(); listener.frame(jpeg); }
                    } catch (SocketTimeoutException ignored) { }
                    long now = System.nanoTime();
                    if (now - lastFrame > 3_000_000_000L) {
                        listener.status("No video yet. Check the camera and its Wi-Fi connection.");
                        if (now - lastCommand > 3_000_000_000L) {
                            command(socket, 0x46); lastCommand = now; assembler.reset();
                        }
                    }
                }
            } finally {
                try { command(socket, 0x37); } catch (Exception ignored) { }
            }
        } catch (Exception e) {
            if (running) listener.status("Connection ended: " + e.getClass().getSimpleName());
        }
    }
}
