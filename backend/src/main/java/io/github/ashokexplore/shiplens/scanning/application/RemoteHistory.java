package io.github.ashokexplore.shiplens.scanning.application;

import java.nio.file.Path;

/** Brings the history of a repository on a remote host into a local folder, ready to be read. */
public interface RemoteHistory {

    /**
     * Fetches every branch and tag into {@code folder}, creating it on first use and adding only
     * what is new afterwards. Only history is stored: no files are checked out.
     *
     * @param url   the repository link, already checked against the allowed hosts
     * @param token the access token to present, or null to connect without signing in
     * @throws ScanFailedException with a reason the user can act on
     */
    void fetch(Path folder, String url, String host, String token);
}
