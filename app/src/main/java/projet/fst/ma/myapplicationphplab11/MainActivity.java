package projet.fst.ma.myapplicationphplab11;

import android.Manifest;
import android.annotation.SuppressLint;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.net.Uri;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.telephony.TelephonyManager;
import android.util.Log;
import android.view.View;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;

import com.android.volley.Request;
import com.android.volley.toolbox.StringRequest;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

import projet.fst.ma.myapplicationphplab11.databinding.ActivityMainBinding;

public class MainActivity extends AppCompatActivity {

    private ActivityMainBinding binding;
    private LocationManager locationManager;
    private static final String TAG = "GPS_LOG";
    
    private double currentLat = 0;
    private double currentLon = 0;
    private boolean isAutoSendEnabled = false;
    private StringBuilder historyLogBuilder = new StringBuilder();
    
    private final String insertUrl = "http://10.0.2.2/projet_lab11/createPosition.php";

    private final ActivityResultLauncher<String[]> requestPermissionLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestMultiplePermissions(), result -> {
                if (result.getOrDefault(Manifest.permission.ACCESS_FINE_LOCATION, false)) {
                    startLocationUpdates();
                } else {
                    Toast.makeText(this, "Permission GPS requise", Toast.LENGTH_SHORT).show();
                }
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityMainBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        locationManager = (LocationManager) getSystemService(Context.LOCATION_SERVICE);

        // Configuration des écouteurs et services
        initListeners();
        monitorBattery();
    }

    private void initListeners() {
        binding.btnCheckPermissions.setOnClickListener(v -> checkPermissionsAndStart());
        
        binding.btnFetchData.setOnClickListener(v -> {
            if (currentLat != 0) {
                addPositionToServer(currentLat, currentLon);
            } else {
                Toast.makeText(this, "Attente du signal GPS...", Toast.LENGTH_SHORT).show();
            }
        });

        binding.switchAutoSend.setOnCheckedChangeListener((buttonView, isChecked) -> {
            isAutoSendEnabled = isChecked;
            String msg = isChecked ? "Synchronisation activée" : "Synchronisation désactivée";
            Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
        });

        binding.btnOpenMap.setOnClickListener(v -> {
            if (currentLat != 0 && currentLon != 0) {
                String uri = String.format(Locale.ENGLISH, "geo:%f,%f?q=%f,%f(Position)", currentLat, currentLon, currentLat, currentLon);
                Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(uri));
                startActivity(intent);
            }
        });

        binding.btnClearLog.setOnClickListener(v -> {
            historyLogBuilder.setLength(0);
            binding.historyLog.setText("Aucun envoi effectué.");
        });
    }

    private void monitorBattery() {
        BroadcastReceiver batteryReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                int level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
                int scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1);
                int batteryPct = (int) ((level / (float) scale) * 100);
                binding.batteryLevelText.setText(batteryPct + "%");
                
                if (batteryPct < 15) {
                    binding.batteryIcon.setImageResource(android.R.drawable.ic_lock_idle_low_battery);
                } else {
                    binding.batteryIcon.setImageResource(android.R.drawable.ic_lock_idle_charging);
                }
            }
        };
        registerReceiver(batteryReceiver, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
    }

    private void checkPermissionsAndStart() {
        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            requestPermissionLauncher.launch(new String[]{
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION,
                    Manifest.permission.READ_PHONE_STATE
            });
        } else {
            startLocationUpdates();
        }
    }

    @SuppressLint("MissingPermission")
    private void startLocationUpdates() {
        try {
            if (locationManager != null) {
                locationManager.requestLocationUpdates(LocationManager.GPS_PROVIDER, 5000, 10, locationListener);
                binding.statusTextView.setText("Tracking Actif");
                binding.btnCheckPermissions.setEnabled(false);
                binding.btnCheckPermissions.setText("Tracking en cours...");
            }
        } catch (Exception e) {
            Log.e(TAG, "Erreur GPS", e);
            binding.statusTextView.setText("Erreur GPS");
        }
    }

    private final LocationListener locationListener = new LocationListener() {
        @Override
        public void onLocationChanged(@NonNull Location location) {
            currentLat = location.getLatitude();
            currentLon = location.getLongitude();
            
            // Calcul de la vitesse (m/s converti en km/h)
            float speedKmH = (location.getSpeed() * 3600) / 1000;
            binding.speedText.setText(String.format(Locale.FRANCE, "Vitesse: %.1f km/h", speedKmH));

            String info = String.format(Locale.FRANCE, 
                "Lat: %.6f | Lon: %.6f\nAlt: %.1f m | Acc: %.1f m",
                currentLat, currentLon, location.getAltitude(), location.getAccuracy());
            
            binding.resultTextView.setText(info);
            binding.btnOpenMap.setVisibility(View.VISIBLE);
            
            if (isAutoSendEnabled) {
                addPositionToServer(currentLat, currentLon);
            }
        }
    };

    private void addPositionToServer(double lat, double lon) {
        String time = new SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(new Date());
        
        StringRequest request = new StringRequest(Request.Method.POST, insertUrl,
                response -> {
                    String logEntry = "[" + time + "] Succès : Envoyé\n";
                    updateHistory(logEntry);
                    binding.statusTextView.setText("Dernier envoi : " + time);
                },
                error -> {
                    String logEntry = "[" + time + "] Échec : " + (error.getMessage() != null ? "Erreur" : "Serveur OFF") + "\n";
                    updateHistory(logEntry);
                }
        ) {
            @Override
            protected Map<String, String> getParams() {
                Map<String, String> params = new HashMap<>();
                SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault());
                params.put("latitude", String.valueOf(lat));
                params.put("longitude", String.valueOf(lon));
                params.put("date_position", sdf.format(new Date()));
                params.put("imei", getDeviceIdentifier());
                return params;
            }
        };

        VolleySingleton.getInstance(this).addToRequestQueue(request);
    }

    private void updateHistory(String entry) {
        historyLogBuilder.insert(0, entry);
        if (historyLogBuilder.length() > 500) { // Limite la taille du log
            historyLogBuilder.setLength(500);
        }
        binding.historyLog.setText(historyLogBuilder.toString());
    }

    @SuppressLint("HardwareIds")
    private String getDeviceIdentifier() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            return Settings.Secure.getString(getContentResolver(), Settings.Secure.ANDROID_ID);
        } else {
            TelephonyManager tm = (TelephonyManager) getSystemService(Context.TELEPHONY_SERVICE);
            if (ActivityCompat.checkSelfPermission(this, Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED) {
                return (tm != null) ? tm.getDeviceId() : "unknown";
            }
            return "no_id";
        }
    }
}
