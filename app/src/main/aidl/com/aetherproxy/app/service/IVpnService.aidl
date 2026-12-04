package com.aetherproxy.app.service;

import com.aetherproxy.app.service.IVpnStateListener;

interface IVpnService {
    String getStatus();
    void registerListener(IVpnStateListener listener);
    void unregisterListener(IVpnStateListener listener);
}
