package dev.minceraft.sonus.web.adapter.util;
// Created by booky10 in Sonus (9:38 PM 02.03.2026)

import dev.minceraft.sonus.common.data.RotatedVec3d;
import dev.minceraft.sonus.common.data.Vec3d;
import org.jspecify.annotations.NullMarked;

@NullMarked
public final class AudioSpatialToStereoUtil {

    private static final double DEG_TO_RAD = Math.PI / 180d;

    private AudioSpatialToStereoUtil() {
    }

    // no proper ITD or ILD calculations, but good enough
    public static void process(
            short[] audio, Vec3d srcPos, RotatedVec3d listenerPos,
            short[] dstLeftAudio, short[] dstRightAudio
    ) {
        double diffX = srcPos.getX() - listenerPos.getX();
        double diffY = srcPos.getY() - listenerPos.getY();
        double diffZ = srcPos.getZ() - listenerPos.getZ();

        // rotate
        double yaw = listenerPos.getYaw() * DEG_TO_RAD;
        double cosYaw = Math.cos(yaw);
        double sinYaw = Math.sin(yaw);
        double right = -cosYaw * diffX - sinYaw * diffZ;
        double forward = -sinYaw * diffX + cosYaw * diffZ;
        double horizontal = Math.sqrt(right * right + forward * forward);

        // distance attenuation
        double distance = Math.sqrt(diffX * diffX + diffY * diffY + diffZ * diffZ);
        double refDist = 1;
        double linearRolloff = 1;
        double distanceGain = refDist / (refDist + linearRolloff * Math.max(0, distance - refDist));

        // panning: right = +1, left = -1, in front of the listener = 0
        double pan = horizontal < 1e-6d ? 0 : Math.clamp(right / horizontal, -1, 1);
        double angle = (pan + 1) * (Math.PI / 4);
        double leftGain = Math.cos(angle) * distanceGain;
        double rightGain = Math.sin(angle) * distanceGain;

        // apply left/right gain
        for (int i = 0, len = audio.length; i < len; ++i) {
            short s = audio[i];
            dstLeftAudio[i] = (short) (s * leftGain);
            dstRightAudio[i] = (short) (s * rightGain);
        }
    }
}
