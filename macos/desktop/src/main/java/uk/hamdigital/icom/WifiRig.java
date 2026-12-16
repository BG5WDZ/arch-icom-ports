// SPDX-License-Identifier: GPL-3.0-only
// ARCH-ICOM macOS port (modified from ARCH-ICOM by BG2GA, 2026-12); see LICENSE and NOTICE.md.
package uk.hamdigital.icom;
/**
 * WIFI模式下iCom电台操作。
 *
 * @author BGY70Z
 * @date 2023-03-20
 */

import uk.hamdigital.icom.IcomUdpBase.IcomUdpStyle;

import java.io.IOException;

public abstract class WifiRig {
    public interface OnDataEvents {
        void onReceivedCivData(byte[] data);

        void onReceivedWaveData(int sequence, byte[] data);
    }

    public ControlUdp controlUdp;
    public final String ip;
    public final int port;
    public final String userName;
    public final String password;
    public boolean opened = false;
    public boolean isPttOn = false;

    public OnDataEvents onDataEvents;
    /** HF Digital Modes: login and network messages for the app (FT8CN showed them as toasts). */
    public interface OnStatus { void onStatus(String message, boolean ok); }
    public OnStatus onStatus;


    public WifiRig(String ip, int port, String userName, String password) {
        this.ip = ip;
        this.port = port;
        this.userName = userName;
        this.password = password;
    }


    public abstract void start();

    public abstract void setPttOn(boolean on);

    public abstract void sendCivData(byte[] data);

    public abstract void sendWaveData(float[] data);

    /**
     * 关闭各种连接，以及音频
     */
    public abstract void close();


    public void setOnDataEvents(OnDataEvents onDataEvents) {
        this.onDataEvents = onDataEvents;
    }
}
