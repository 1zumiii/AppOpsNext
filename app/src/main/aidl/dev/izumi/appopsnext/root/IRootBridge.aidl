package dev.izumi.appopsnext.root;

interface IRootBridge {
    /**
     * A binder that forwards every transaction to the named system service
     * from the root process, as Shizuku's binder wrapper does from its server.
     */
    IBinder systemService(String name) = 1;

    int getUid() = 2;
}
