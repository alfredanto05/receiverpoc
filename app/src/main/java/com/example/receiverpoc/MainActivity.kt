package com.example.receiverpoc

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.net.wifi.p2p.WifiP2pGroup
import android.net.wifi.p2p.WifiP2pManager
import android.os.Bundle
import android.os.Environment
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.net.ServerSocket

class MainActivity : AppCompatActivity() {
    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 100 && grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            setupWifiDirect() // Automatically continue now that we have permission
        } else {
            tvStatus.text = "App requires Location and Nearby Devices permissions to work."
        }
    }
    companion object {
        // This is what the NFC service broadcasts to the Sender
        var nfcPayload: String = "NOT_READY"
    }
    private fun openReceivedImage(file: File) {
        try {
            // Generate a secure URI for the file using the FileProvider
            val uri = androidx.core.content.FileProvider.getUriForFile(
                this,
                "${packageName}.fileprovider",
                file
            )

            // Create an intent to view an image
            val intent = android.content.Intent(android.content.Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "image/*") // We know it's an image from the sender's photo picker
                addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }

            startActivity(intent)
        } catch (e: Exception) {
            android.widget.Toast.makeText(this, "Could not open image: ${e.message}", android.widget.Toast.LENGTH_LONG).show()
        }
    }
    private lateinit var tvStatus: TextView
    private lateinit var wifiP2pManager: WifiP2pManager
    private lateinit var channel: WifiP2pManager.Channel

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        tvStatus = findViewById(R.id.tvStatus)

        // Request necessary permissions for POC
        val perms = arrayOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.NEARBY_WIFI_DEVICES
        )
        if (checkSelfPermission(perms[0]) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, perms, 100)
        } else {
            setupWifiDirect()
        }
    }

    @SuppressLint("MissingPermission")
    private fun setupWifiDirect() {
        wifiP2pManager = getSystemService(Context.WIFI_P2P_SERVICE) as WifiP2pManager
        channel = wifiP2pManager.initialize(this, mainLooper, null)

        // 1. Force-remove any lingering zombie groups first
        wifiP2pManager.removeGroup(channel, object : WifiP2pManager.ActionListener {
            override fun onSuccess() {
                // Group was removed, now create a fresh one
                createNewGroup()
            }

            override fun onFailure(reason: Int) {
                // No group existed to remove, proceed to create
                createNewGroup()
            }
        })
    }

    @SuppressLint("MissingPermission")
    private fun createNewGroup() {
        wifiP2pManager.createGroup(channel, object : WifiP2pManager.ActionListener {
            override fun onSuccess() {
                tvStatus.text = "Wi-Fi Group Created.\nGenerating passwords..."

                // Android needs a second to actually generate the network details
                // Wait 1000 milliseconds before asking for the group info
                android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
                    getGroupDetailsAndStartServer()
                }, 1000)
            }

            override fun onFailure(reason: Int) {
                tvStatus.text = "Failed to create group."
                Toast.makeText(this@MainActivity, "Group Creation Failed [ERR_P2P_$reason]", Toast.LENGTH_LONG).show()
            }
        })
    }
    @SuppressLint("MissingPermission")
    private fun getGroupDetailsAndStartServer() {
        wifiP2pManager.requestGroupInfo(channel) { group: WifiP2pGroup? ->
            if (group != null) {
                val ssid = group.networkName
                val pass = group.passphrase
                // Store in companion object for the NFC Service to broadcast
                nfcPayload = "$ssid|$pass"

                tvStatus.text = "Ready!\nSSID: $ssid\nTap Sender device to back of phone."
                Toast.makeText(this, "NFC Ready to broadcast!", Toast.LENGTH_SHORT).show()

                startFileServer()
            } else {
                Toast.makeText(this, "Failed to get group info [ERR_GRP_NULL]", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun startFileServer() {
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val serverSocket = ServerSocket(8888)
                withContext(Dispatchers.Main) {
                    Toast.makeText(this@MainActivity, "Listening for file...", Toast.LENGTH_SHORT).show()
                }

                // Wait for the sender to connect and send the file
                val client = serverSocket.accept()
                val outputFile = File(getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), "ReceivedFile_NFC.jpg")

                client.inputStream.use { input ->
                    outputFile.outputStream().use { output ->
                        input.copyTo(output)
                    }
                }

                withContext(Dispatchers.Main) {
                    tvStatus.text = "File received successfully!\nOpening image..."
                    Toast.makeText(this@MainActivity, "Success! Opening file...", Toast.LENGTH_SHORT).show()

                    // Call our new function to pop the image open!
                    openReceivedImage(outputFile)
                }
                serverSocket.close()
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    Toast.makeText(this@MainActivity, "Server Error [ERR_SOCK_${e.message}]", Toast.LENGTH_LONG).show()
                }
            }
        }
    }
    override fun onDestroy() {
        super.onDestroy()
        if (::wifiP2pManager.isInitialized && ::channel.isInitialized) {
            wifiP2pManager.removeGroup(channel, object : WifiP2pManager.ActionListener {
                override fun onSuccess() {}
                override fun onFailure(reason: Int) {}
            })
        }
    }
}