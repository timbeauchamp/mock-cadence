package com.networkwire.mockcadence

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.text.method.ScrollingMovementMethod
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.networkwire.mockcadence.databinding.ActivityMainBinding
import com.networkwire.mockcadence.viewmodel.CadenceSensorViewModel

class MainActivity : AppCompatActivity() {
    
    private lateinit var binding: ActivityMainBinding
    private val viewModel: CadenceSensorViewModel by viewModels()
    
    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val allGranted = permissions.values.all { it }
        if (allGranted) {
            startAdvertising()
        } else {
            Toast.makeText(this, "Bluetooth permissions required", Toast.LENGTH_LONG).show()
            binding.logText.append("ERROR: Bluetooth permissions denied\n")
        }
    }
    
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        
        ViewCompat.setOnApplyWindowInsetsListener(binding.main) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }
        
        setupUI()
        observeViewModel()
        checkPermissionsAndStart()
    }
    
    private fun setupUI() {
        // Setup Material slider
        binding.rpmSlider.addOnChangeListener { _, value, fromUser ->
            if (fromUser) {
                viewModel.setRpm(value.toInt())
            }
        }
        
        // Setup disconnect button
        binding.disconnectButton.setOnClickListener {
            viewModel.disconnectClients()
        }
        
        // Make log scrollable
        binding.logText.movementMethod = ScrollingMovementMethod()
    }
    
    private fun observeViewModel() {
        // Observe RPM changes
        viewModel.currentRpm.observe(this) { rpm ->
            binding.rpmValue.text = rpm.toString()
        }
        
        // Observe advertising state
        viewModel.isAdvertising.observe(this) { isAdvertising ->
            binding.statusText.text = if (isAdvertising) {
                "Advertising"
            } else {
                "Not Advertising"
            }
            
            binding.statusText.setTextColor(
                ContextCompat.getColor(
                    this,
                    if (isAdvertising) android.R.color.holo_green_dark 
                    else android.R.color.holo_red_dark
                )
            )
        }
        
        // Observe connection state
        viewModel.isConnected.observe(this) { isConnected ->
            // Enable disconnect button when connected
            binding.disconnectButton.isEnabled = isConnected
            
            if (isConnected) {
                binding.statusText.text = "Connected"
                binding.statusText.setTextColor(
                    ContextCompat.getColor(this, android.R.color.holo_blue_dark)
                )
            }
        }
        
        // Observe log messages
        viewModel.logMessages.observe(this) { log ->
            binding.logText.text = log
            // Auto-scroll to bottom
            binding.logScrollView.post {
                binding.logScrollView.fullScroll(android.view.View.FOCUS_DOWN)
            }
        }
    }
    
    private fun checkPermissionsAndStart() {
        val permissions = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            arrayOf(
                Manifest.permission.BLUETOOTH_ADVERTISE,
                Manifest.permission.BLUETOOTH_CONNECT
            )
        } else {
            arrayOf(
                Manifest.permission.BLUETOOTH,
                Manifest.permission.BLUETOOTH_ADMIN
            )
        }
        
        val allGranted = permissions.all { permission ->
            ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED
        }
        
        if (allGranted) {
            startAdvertising()
        } else {
            permissionLauncher.launch(permissions)
        }
    }
    
    private fun startAdvertising() {
        viewModel.startAdvertising()
    }
    
    override fun onDestroy() {
        super.onDestroy()
        viewModel.stopAdvertising()
    }
}
