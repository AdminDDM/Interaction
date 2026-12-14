package rolano.interaction;

final class WheelLayout {
    static final double INNER = 0.30;
    static final int CENTER = -1;
    static final int OUTSIDE = -2;

    static int hit(double x, double y, double radius, int count) {
        double d = Math.hypot(x, y) / radius;
        if (d <= INNER) return CENTER;
        if (d > 1 || count == 0) return OUTSIDE;
        return sector(x, y, count);
    }

    static int sector(double x, double y, int count) {
        double angle = (Math.atan2(y, x) + Math.PI) % Math.TAU;
        return Math.min(count - 1, (int) (angle * count / Math.TAU));
    }

    static double labelAngle(int index, int count) {
        if (count == 1) return -Math.PI / 2;
        return (index + 0.5) * Math.TAU / count - Math.PI;
    }
}
