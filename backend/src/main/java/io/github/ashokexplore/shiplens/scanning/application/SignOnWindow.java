package io.github.ashokexplore.shiplens.scanning.application;

/**
 * Signs the user in to a Git host through the host's own sign-on window on this computer, so
 * the user never has to create or paste an access token.
 */
public interface SignOnWindow {

    /**
     * Opens the sign-on window for {@code host} and waits for the user to finish.
     *
     * @param host an allowed host, already checked
     * @return the access the host granted; a secret, to be held in memory only
     * @throws io.github.ashokexplore.shiplens.shared.error.InvalidRequestException with a reason the user
     *         can act on, when sign-on is not available, is cancelled or takes too long
     */
    String signIn(String host);
}
