package com.example.receiverpoc

import android.nfc.cardemulation.HostApduService
import android.os.Bundle

class MyHostApduService : HostApduService() {
    override fun processCommandApdu(commandApdu: ByteArray?, extras: Bundle?): ByteArray {
        // If we receive the SELECT AID command from the Sender
        if (commandApdu != null && commandApdu.size >= 2 && commandApdu[1] == 0xA4.toByte()) {
            val payload = MainActivity.nfcPayload.toByteArray(Charsets.UTF_8)
            val successBytes = byteArrayOf(0x90.toByte(), 0x00.toByte())
            return payload + successBytes
        }
        return byteArrayOf(0x00.toByte(), 0x00.toByte())
    }

    override fun onDeactivated(reason: Int) {}
}