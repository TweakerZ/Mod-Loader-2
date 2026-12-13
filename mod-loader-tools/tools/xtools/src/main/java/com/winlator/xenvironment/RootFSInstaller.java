package com.winlator.xenvironment;

/**
 * The root filesystem asset and its version. This app unpacks it itself from
 * EngineInstaller, so only the names live here.
 */
public abstract class RootFSInstaller {
    public static final byte LATEST_VERSION = 24; // TODO increment it on rootfs update
    public static final byte UPDATE_WINEPREFIX_VERSION = 16; // set it if main wine version change
    public static final String FILENAME = "rootfs.tzst";
}
