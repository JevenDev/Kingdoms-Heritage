package com.jvn.kingdomsheritage.client;

final class CarouselMotion {
    private static final float RESPONSE = 14;
    private float from;
    private float velocity;
    private int selected;
    private long started;
    private boolean initialized;
    private double scrollRemainder;

    int selected() { return selected; }

    void snap(int index, long now) {
        from = selected = index;
        velocity = 0;
        started = now;
        initialized = true;
    }

    void select(int index, long now) {
        if (!initialized) {
            snap(index, now);
            return;
        }
        if (selected == index) return;
        Motion current = motion(now);
        from = current.position;
        velocity = current.velocity;
        selected = index;
        started = now;
    }

    void wrap(int count) {
        int wrapped = Math.floorMod(selected, count);
        from += wrapped - selected;
        selected = wrapped;
    }

    int scrollSteps(double delta) {
        if (Math.signum(delta) != Math.signum(scrollRemainder)) scrollRemainder = 0;
        scrollRemainder += delta;
        int steps = (int) scrollRemainder;
        scrollRemainder -= steps;
        return steps;
    }

    float position(long now) {
        return motion(now).position;
    }

    boolean moving(long now) {
        Motion current = motion(now);
        return current.position != selected || current.velocity != 0;
    }

    private Motion motion(long now) {
        // closed-form spring motion keeps retargeting independent of frame rate
        float elapsed = Math.max(0, (now - started) / 1000F);
        float offset = from - selected;
        float coefficient = velocity + RESPONSE * offset;
        float decay = (float) Math.exp(-RESPONSE * elapsed);
        float position = selected + (offset + coefficient * elapsed) * decay;
        float speed = (velocity - RESPONSE * coefficient * elapsed) * decay;
        if (Math.abs(position - selected) < 0.003F && Math.abs(speed) < 0.04F) return new Motion(selected, 0);
        return new Motion(position, speed);
    }

    private record Motion(float position, float velocity) {}
}
