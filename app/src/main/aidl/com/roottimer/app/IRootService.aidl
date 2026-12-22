package com.roottimer.app;

import com.roottimer.app.IRootCallback;

interface IRootService {
    void runExploit(IRootCallback callback);
    String execShell(String command, long timeoutMs);
    boolean isReady();
    boolean isRooted();
    void destroy();
}
