package com.aetherproxy.app.service;

oneway interface IVpnStateListener {
    void onStateChanged(String statusJson);
}
