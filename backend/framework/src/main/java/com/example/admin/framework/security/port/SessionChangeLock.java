package com.example.admin.framework.security.port;

/** Hold until transaction completion, including the synchronous after-commit callbacks. */
public interface SessionChangeLock {
    void hold(long userId);
}
