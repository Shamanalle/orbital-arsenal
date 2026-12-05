package com.kasper.orbitalarsenal.common.model;

/**
 * Immutable 3D vector for platform-independent ballistic, physics, and frontier math.
 */
public record Vec3(double x, double y, double z) {

    public static final Vec3 ZERO = new Vec3(0.0, 0.0, 0.0);
    public static final Vec3 UP = new Vec3(0.0, 1.0, 0.0);
    public static final Vec3 DOWN = new Vec3(0.0, -1.0, 0.0);

    public Vec3 add(Vec3 other) {
        return new Vec3(this.x + other.x, this.y + other.y, this.z + other.z);
    }

    public Vec3 add(double dx, double dy, double dz) {
        return new Vec3(this.x + dx, this.y + dy, this.z + dz);
    }

    public Vec3 sub(Vec3 other) {
        return new Vec3(this.x - other.x, this.y - other.y, this.z - other.z);
    }

    public Vec3 sub(double dx, double dy, double dz) {
        return new Vec3(this.x - dx, this.y - dy, this.z - dz);
    }

    public Vec3 scale(double factor) {
        return new Vec3(this.x * factor, this.y * factor, this.z * factor);
    }

    public double lengthSquared() {
        return x * x + y * y + z * z;
    }

    public double length() {
        return Math.sqrt(lengthSquared());
    }

    public Vec3 normalize() {
        double lenSq = lengthSquared();
        if (lenSq < 1.0e-12) {
            return ZERO;
        }
        double inv = 1.0 / Math.sqrt(lenSq);
        return new Vec3(x * inv, y * inv, z * inv);
    }

    public double dot(Vec3 other) {
        return this.x * other.x + this.y * other.y + this.z * other.z;
    }

    public Vec3 cross(Vec3 other) {
        return new Vec3(
                this.y * other.z - this.z * other.y,
                this.z * other.x - this.x * other.z,
                this.x * other.y - this.y * other.x
        );
    }

    public double distanceSquaredTo(Vec3 other) {
        double dx = this.x - other.x;
        double dy = this.y - other.y;
        double dz = this.z - other.z;
        return dx * dx + dy * dy + dz * dz;
    }

    public double distanceTo(Vec3 other) {
        return Math.sqrt(distanceSquaredTo(other));
    }

    public double horizontalDistanceTo(Vec3 other) {
        return Math.hypot(this.x - other.x, this.z - other.z);
    }

    public Vec3 lerp(Vec3 other, double t) {
        return new Vec3(
                this.x + (other.x - this.x) * t,
                this.y + (other.y - this.y) * t,
                this.z + (other.z - this.z) * t
        );
    }

    public boolean isFinite() {
        return Double.isFinite(x) && Double.isFinite(y) && Double.isFinite(z);
    }
}
