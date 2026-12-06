package local.otoscope.viewer;

/** Monotonic-time decisions shared by the Android controller and JVM tests. */
public final class AutoConnectPolicy {
    public enum Phase { WAITING, REQUESTING, STREAMING, PAUSED }
    public Phase phase = Phase.WAITING;
    private long earliest, observationAfter = -1, lastFrame;
    public boolean request(long now, long seenAt) {
        if (phase != Phase.WAITING || now < earliest || seenAt <= observationAfter
                || seenAt < 0 || seenAt > now || now - seenAt > 20000) return false;
        phase = Phase.REQUESTING; return true;
    }
    public void available(long now) { if (phase == Phase.REQUESTING) { phase = Phase.STREAMING; lastFrame = now; } }
    public void frame(long now) { if (phase == Phase.STREAMING) lastFrame = now; }
    public boolean timedOut(long now) { return phase == Phase.STREAMING && now - lastFrame >= 7000; }
    public void released(long now) { phase = Phase.WAITING; earliest = now + 15000; observationAfter = now; }
    public void pause() { phase = Phase.PAUSED; }
    public void resume() { phase = Phase.WAITING; earliest = 0; observationAfter = -1; }
}
