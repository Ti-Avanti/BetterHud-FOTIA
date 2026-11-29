package kr.toxicity.hud.api.bukkit.nms;

import lombok.Getter;

/**
 * Represents server's version.
 */
@Getter
public enum NMSVersion {
    /**
     * 1.21.4
     */
    V1_21_R3(46),
    /**
     * 1.21.5
     */
    V1_21_R4(55),
    /**
     * 1.21.6-1.21.8
     */
    V1_21_R5(64),
    /**
     * 1.21.9-1.21.10
     */
    V1_21_R6(69),
    /**
     * 1.21.11
     */
    V1_21_R7(75),
    /**
     * 26.1
     */
    V26_R1(84),
    /**
     * 26.2
     */
    V26_R2(88),
    /** Minecraft 26.3 uses resource pack format 97.1. */
    V26_R3(97, 1)
    ;
    /**
     * That client version's resource pack mcmeta version.
     */
    private final int metaVersion;

    private final int metaMinorVersion;

    NMSVersion(int metaVersion) {
        this(metaVersion, 0);
    }

    NMSVersion(int metaVersion, int metaMinorVersion) {
        this.metaVersion = metaVersion;
        this.metaMinorVersion = metaMinorVersion;
    }
}
