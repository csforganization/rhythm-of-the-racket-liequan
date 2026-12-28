package io.github.hiroaaaa.ballsports.core.util;

/**
 * Pure-Java top-down tabletop camera state machine, ceiling-clearance clamping,
 * and seat-oriented pose geometry shared by Mahjong, Card tables, and future board games
 * (zero Minecraft client dependencies).
 */
public final class TableTopDownMath {

    /** Smooth transition duration (~7 ticks at 20 TPS, within 6-8 tick window). */
    public static final float TRANSITION_SECONDS = 0.35F;
    public static final double DEFAULT_CEILING_MARGIN = 0.25D;
    public static final double MAHJONG_DESIRED_HEIGHT = 2.70D;
    public static final double CARD_DESIRED_HEIGHT = 2.80D;
    public static final double XIANGQI_DESIRED_HEIGHT = 2.05D;
    public static final float MAHJONG_BASE_PITCH = 75.0F;
    public static final float CARD_BASE_PITCH = 76.0F;
    public static final float XIANGQI_BASE_PITCH = 78.0F;
    public static final double MIN_SAFE_HEIGHT = 0.45D;
    public static final double MIN_ZOOM = 1.0D;
    public static final double MIN_OVERHEAD_ZOOM = 0.55D;
    public static final double MAX_ZOOM = 2.2D;
    public static final double ZOOM_STEP = 0.15D;
    public static final double ZOOM_SMOOTH_RATE = 14.0D;

    private TableTopDownMath() {
    }

    public static final class Pose {
        public final double x;
        public final double y;
        public final double z;
        public final float yaw;
        public final float pitch;
        public final double effectiveHeight;

        public Pose(double x, double y, double z, float yaw, float pitch, double effectiveHeight) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.yaw = yaw;
            this.pitch = pitch;
            this.effectiveHeight = effectiveHeight;
        }
    }

    public enum DragMode { FIRST_PERSON_LOOK, THIRD_PERSON_ORBIT }

    public static final class Drag {
        private DragMode mode = DragMode.THIRD_PERSON_ORBIT;
        private boolean overhead;
        private int perspective;
        private float lookYaw, lookPitch;

        public DragMode route(boolean topDown, boolean firstPerson, int cameraType) {
            DragMode next = !topDown && firstPerson ? DragMode.FIRST_PERSON_LOOK : DragMode.THIRD_PERSON_ORBIT;
            if (mode != next || overhead != topDown || perspective != cameraType) release();
            mode = next;
            overhead = topDown;
            perspective = cameraType;
            return mode;
        }

        public float lookYaw() { return lookYaw; }
        public float lookPitch() { return lookPitch; }

        private boolean armed, dragging;
        private double dx, dy;
        private float yaw, pitch, targetYaw, targetPitch;

        public boolean press(boolean blank) {
            release();
            armed = blank;
            return armed;
        }

        public boolean move(double x, double y, float basePitch) {
            return move(x, y, basePitch, 0, 0);
        }

        public boolean move(double x, double y, float basePitch, float playerYaw, float playerPitch) {
            if (!armed || !Double.isFinite(x) || !Double.isFinite(y)) return false;
            dx += x;
            dy += y;
            if (!dragging && dx * dx + dy * dy < 16) return false;
            dragging = true;
            if (mode == DragMode.FIRST_PERSON_LOOK) {
                lookYaw = playerYaw + (float)(dx * 0.35D);
                lookPitch = clampFloat(playerPitch + (float)(dy * 0.25D), -85, 85);
                dx = dy = 0;
                return true;
            }
            targetYaw = normalizeYaw(targetYaw + (float)(dx * 0.35D));
            targetPitch = clampFloat(targetPitch + (float)(dy * 0.25D), 18 - basePitch, 85 - basePitch);
            dx = dy = 0;
            return true;
        }

        public void step(double dt) {
            float alpha = (float)(1 - Math.exp(-24 * dt));
            yaw = normalizeYaw(yaw + normalizeYaw(targetYaw - yaw) * alpha);
            pitch += (targetPitch - pitch) * alpha;
        }

        public float yaw() { return yaw; }
        public float pitch(float base) { return clampFloat(base + pitch, 18, 85); }
        public boolean armed() { return armed; }

        public boolean release() {
            boolean click = armed && !dragging;
            armed = dragging = false;
            dx = dy = 0;
            return click;
        }

        public void reset() {
            release();
            yaw = pitch = targetYaw = targetPitch = 0;
        }
    }

    public static final class State {
        private boolean enabled;
        private float blend;
        private boolean seated;
        private int tableKind;
        private int tableX;
        private int tableY;
        private int tableZ;
        private int seatIndex = -1;
        private double focusX;
        private double focusZ;

        public boolean isEnabled() {
            return enabled;
        }

        public float blend() {
            return blend;
        }

        public float smoothBlend() {
            float b = Math.max(0.0F, Math.min(1.0F, blend));
            return b * b * (3.0F - 2.0F * b);
        }

        public boolean isSeated() {
            return seated;
        }

        public int tableKind() {
            return tableKind;
        }

        public int seatIndex() {
            return seatIndex;
        }

        public double focusX() {
            return focusX;
        }

        public double focusZ() {
            return focusZ;
        }

        /**
         * Updates the active seating session. Always starts in first-person when newly seated
         * or changing seats/tables, and resets immediately when dismounting or ending.
         */
        public void updateSession(boolean seatedActive, int kind, int tx, int ty, int tz, int seat) {
            if (!seatedActive) {
                seated = false;
                enabled = false;
                tableKind = 0;
                seatIndex = -1;
                focusX = 0.0D;
                focusZ = 0.0D;
                return;
            }
            boolean sameSession = seated && tableKind == kind
                    && tableX == tx && tableY == ty && tableZ == tz && seatIndex == seat;
            if (!sameSession) {
                seated = true;
                enabled = false;
                tableKind = kind;
                tableX = tx;
                tableY = ty;
                tableZ = tz;
                seatIndex = seat;
                focusX = 0.0D;
                focusZ = 0.0D;
            }
        }

        public void onSameTableSeatChanged(int kind, int tx, int ty, int tz, int newSeat) {
            if (seated && tableKind == kind && tableX == tx && tableY == ty && tableZ == tz) {
                seatIndex = newSeat;
                focusX = 0.0D;
                focusZ = 0.0D;
            }
        }

        public boolean toggle() {
            if (!seated) {
                return false;
            }
            enabled = !enabled;
            focusX = 0.0D;
            focusZ = 0.0D;
            return enabled;
        }

        public void reset() {
            enabled = false;
            blend = 0.0F;
            seated = false;
            tableKind = 0;
            tableX = 0;
            tableY = 0;
            tableZ = 0;
            seatIndex = -1;
            focusX = 0.0D;
            focusZ = 0.0D;
        }

        public float stepBlend(double dtSeconds) {
            return stepBlend(dtSeconds, false);
        }

        public float stepBlend(double dtSeconds, boolean orbit) {
            double dt = Math.max(0.001D, Math.min(0.1D, dtSeconds));
            float step = (float) (dt / TRANSITION_SECONDS);
            if (enabled || orbit) {
                blend = Math.min(1.0F, blend + step);
            } else {
                blend = Math.max(0.0F, blend - step);
            }
            return blend;
        }

        public void applyFocusDelta(double dx, double dz) {
            applyFocusDelta(dx, dz, 1.5D);
        }

        public void applyFocusDelta(double dx, double dz, double limit) {
            if (!Double.isFinite(dx) || !Double.isFinite(dz)) return;
            focusX = clamp(focusX + dx, -limit, limit);
            focusZ = clamp(focusZ + dz, -limit, limit);
        }
    }

    /** Pure-Java smooth tabletop scroll-zoom state machine (zero MC dependencies). */
    public static final class ZoomState {
        private double targetZoom = MIN_ZOOM;
        private double currentZoom = MIN_ZOOM;

        public double targetZoom() {
            return targetZoom;
        }

        public double currentZoom() {
            return currentZoom;
        }

        public boolean isZoomed() {
            return Math.abs(targetZoom - 1) > 1.0e-4D || Math.abs(currentZoom - 1) > 1.0e-4D;
        }

        public boolean adjustByScroll(double delta) {
            return adjustByScroll(delta, false);
        }

        public boolean adjustByScroll(double delta, boolean overhead) {
            if (!Double.isFinite(delta) || delta == 0.0D) {
                return false;
            }
            double dir = delta > 0.0D ? 1.0D : -1.0D;
            double next = clamp(targetZoom + dir * ZOOM_STEP, overhead ? MIN_OVERHEAD_ZOOM : MIN_ZOOM, MAX_ZOOM);
            targetZoom = Math.round(next * 100.0D) / 100.0D;
            return true;
        }

        public double step(double dtSeconds) {
            if (!Double.isFinite(dtSeconds) || dtSeconds <= 0.0D) {
                return currentZoom;
            }
            double dt = Math.min(0.1D, dtSeconds);
            double alpha = 1.0D - Math.exp(-ZOOM_SMOOTH_RATE * dt);
            currentZoom += (targetZoom - currentZoom) * alpha;
            if (Math.abs(targetZoom - currentZoom) <= 1.0e-4D) {
                currentZoom = targetZoom;
            }
            currentZoom = clamp(currentZoom, MIN_OVERHEAD_ZOOM, MAX_ZOOM);
            return currentZoom;
        }

        public void reset() {
            targetZoom = MIN_ZOOM;
            currentZoom = MIN_ZOOM;
        }

        public double applyToFov(double baseFovDeg) {
            if (!Double.isFinite(baseFovDeg) || baseFovDeg <= 0.0D || Math.abs(currentZoom - 1) <= 1.0e-5D) {
                return baseFovDeg;
            }
            if (currentZoom < 1) {
                double widest = Math.max(120, baseFovDeg + 5);
                return Math.min(widest, Math.toDegrees(2 * Math.atan(Math.tan(Math.toRadians(baseFovDeg * .5)) / currentZoom)));
            }
            return Math.max(10.0D, baseFovDeg / currentZoom);
        }
    }

    /** Shorten the tilt as well as the distance: the near edge must stay in front of the camera. */
    public static float boardPitch(float pitch, double height, double desiredHeight) {
        if (height >= desiredHeight) return pitch;
        double fraction = height / desiredHeight;
        return (float) (90 - (90 - pitch) * fraction * fraction);
    }

    public static double overviewFov(double halfWidth, double halfDepth, double height, double pitch,
                                      double bias, double aspect, double usableHeight) {
        return overviewFov(halfWidth, halfDepth, height, pitch, bias, aspect, usableHeight, 115);
    }

    /** Fit the near and far edges independently since the near edge projects larger in a tilted view. */
    public static double overviewFov(double halfWidth, double halfDepth, double height, double pitch,
                                      double bias, double aspect, double usableHeight, double maxFov) {
        double angle = Math.toRadians(pitch);
        double sin = Math.sin(angle), cos = Math.cos(angle);
        double distance = height / sin;
        double near = halfDepth - bias, far = halfDepth + bias;
        double nearest = Math.max(.01, distance - near * cos);
        double vertical = Math.max(near / nearest, far / (distance + far * cos)) * sin / usableHeight;
        double horizontal = halfWidth / (nearest * Math.max(.1, aspect) * .9);
        return Math.min(maxFov, Math.toDegrees(2 * Math.atan(Math.max(vertical, horizontal))));
    }

    /**
     * Clamps desired camera height above the tabletop felt against an overhead ceiling block Y
     * while preserving at least {@code margin} blocks of headroom so the camera never clips into
     * ceiling blocks or hanging chandeliers.
     */
    public static double clampHeightForCeiling(double feltY,
                                               double desiredHeight,
                                               double ceilingY,
                                               double margin) {
        double clampedDesired = Math.max(MIN_SAFE_HEIGHT, desiredHeight);
        if (!Double.isFinite(ceilingY)) {
            return clampedDesired;
        }
        double safeMargin = Math.max(0.05D, margin);
        double maxAllowed = Math.max(MIN_SAFE_HEIGHT, (ceilingY - safeMargin) - feltY);
        return Math.min(clampedDesired, maxAllowed);
    }

    /**
     * Computes a top-down overhead pose positioned slightly behind the table center on the
     * local player's side so the player's own seat always sits at the bottom of the screen.
     *
     * @param seatFacingYawDeg MC yaw facing from the local seat toward table center
     * @param lookBiasTowardSeat horizontal offset along seat-to-center axis to keep own hand framed
     * @param focusLocalX seat-local right offset (positive = screen right) for overhead aim panning
     * @param focusLocalZ seat-local toward-seat offset (positive = screen bottom / toward own hand)
     */
    public static Pose computeTopDownPose(double centerX,
                                            double feltY,
                                            double centerZ,
                                            float seatFacingYawDeg,
                                            double desiredHeight,
                                            double ceilingY,
                                            double ceilingMargin,
                                            float basePitchDeg,
                                            double lookBiasTowardSeat,
                                            double focusLocalX,
                                            double focusLocalZ,
                                            boolean mahjongAimPan) {
        double h = clampHeightForCeiling(feltY, desiredHeight, ceilingY, ceilingMargin);
        float pitch = clampFloat(basePitchDeg, 65.0F, 85.0F);
        double pitchRad = Math.toRadians(pitch);
        double yawRad = Math.toRadians(seatFacingYawDeg);

        // Standard MC horizontal basis for yaw: forward = (-sin, cos), right = (-cos, -sin), back = (sin, -cos)
        double fwdX = -Math.sin(yawRad);
        double fwdZ = Math.cos(yawRad);
        double rightX = -Math.cos(yawRad);
        double rightZ = -Math.sin(yawRad);
        double backX = -fwdX;
        double backZ = -fwdZ;

        // Translate camera and target together. Looking past the camera must never flip yaw at the near edge.
        double aimHeight = mahjongAimPan ? 0.055D : 0.0D;
        double backDist = lookBiasTowardSeat + focusLocalZ + (h - aimHeight) / Math.tan(pitchRad);
        double camX = centerX + rightX * focusLocalX + backX * backDist;
        double camZ = centerZ + rightZ * focusLocalX + backZ * backDist;
        return new Pose(camX, feltY + h, camZ, normalizeYaw(seatFacingYawDeg), pitch, h);
    }

    public static double[] lookDirectionFromYawPitch(float yawDeg, float pitchDeg) {
        double yawRad = Math.toRadians(yawDeg);
        double pitchRad = Math.toRadians(pitchDeg);
        double cosP = Math.cos(pitchRad);
        return new double[]{
                -Math.sin(yawRad) * cosP,
                -Math.sin(pitchRad),
                Math.cos(yawRad) * cosP
        };
    }

    public static float normalizeYaw(float yawDeg) {
        float y = yawDeg % 360.0F;
        if (y >= 180.0F) {
            y -= 360.0F;
        }
        if (y < -180.0F) {
            y += 360.0F;
        }
        return y;
    }

    /**
     * Computes camera yaw (degrees) from table horizontal facing vector and seat index:
     * seat 0 (Red) looks along table facing so Red sits at screen bottom;
     * seat 1 (Black) rotates 180 degrees so Black sits at screen bottom.
     */
    public static float xiangqiSeatFacingYaw(int facingOffsetX, int facingOffsetZ, int seatIndex) {
        int lx = (seatIndex & 1) == 0 ? facingOffsetX : -facingOffsetX;
        int lz = (seatIndex & 1) == 0 ? facingOffsetZ : -facingOffsetZ;
        return normalizeYaw((float) Math.toDegrees(Math.atan2(-lx, lz)));
    }

    private static double clamp(double v, double min, double max) {
        return Math.max(min, Math.min(max, v));
    }

    private static float clampFloat(float v, float min, float max) {
        return Math.max(min, Math.min(max, v));
    }
}
