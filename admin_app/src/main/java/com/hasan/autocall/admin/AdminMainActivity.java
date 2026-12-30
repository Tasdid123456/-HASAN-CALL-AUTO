package com.hasan.autocall.admin;

import android.app.AlertDialog;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Shader;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.InputType;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import java.util.ArrayList;
import java.util.List;

/**
 * 20. AdminMainActivity.java
 * 𝗔𝗨𝗧𝗢 𝗖𝗔𝗟𝗟 𝗔𝗗𝗠𝗜𝗡 𝗛𝗔𝗦𝗔𝗡 — Shared App Icon: https://myalor-hawa.shop/uploads/1798540766_file_00000000868492119e224f6a2953e4f2.png
 * - Approve Pending devices installing 𝗛𝗔𝗦𝗔𝗡 𝗔𝗨𝗧𝗢 𝗖𝗔𝗟𝗟
 * - View all running phones & click any phone name to set duration (10 min+)
 * - All-Time ON / All-Time OFF controls
 * Note: Connect SYNC_API_URL below to your own REST server to sync across phones.
 */
public class AdminMainActivity extends AppCompatActivity {

    public static final String SYNC_API_URL = "https://your-server.example.com/api/devices";

    static class DeviceRecord {
        String id;
        String name;
        String status; // pending | active | blocked | expired
        String mode;   // timed | all_time_on | all_time_off
        long remainingSeconds;

        DeviceRecord(String id, String name, String status, String mode, long remainingSeconds) {
            this.id = id;
            this.name = name;
            this.status = status;
            this.mode = mode;
            this.remainingSeconds = remainingSeconds;
        }
    }

    private final List<DeviceRecord> devices = new ArrayList<>();
    private LinearLayout listContainer;
    private TextView tvAdminTitle;
    private TextView tvSummary;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private float shift = 0f;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_admin);

        tvAdminTitle = findViewById(R.id.tvAdminTitle);
        tvSummary = findViewById(R.id.tvAdminSummary);
        listContainer = findViewById(R.id.llDeviceList);

        startTitleAnimation();
        seedInitialDevices();
        renderDevices();

        findViewById(R.id.btnAdminApproveAll).setOnClickListener(v -> {
            for (DeviceRecord d : devices) {
                if ("pending".equals(d.status)) {
                    d.status = "active";
                    d.mode = "timed";
                    d.remainingSeconds = 60 * 60;
                }
            }
            renderDevices();
            Toast.makeText(this, "All pending phones approved (60 min)", Toast.LENGTH_SHORT).show();
        });

        findViewById(R.id.btnAdminAllOn).setOnClickListener(v -> {
            for (DeviceRecord d : devices) {
                d.status = "active";
                d.mode = "all_time_on";
                d.remainingSeconds = 0;
            }
            renderDevices();
        });

        findViewById(R.id.btnAdminAllOff).setOnClickListener(v -> {
            for (DeviceRecord d : devices) {
                d.status = "blocked";
                d.mode = "all_time_off";
                d.remainingSeconds = 0;
            }
            renderDevices();
        });

        handler.postDelayed(new Runnable() {
            @Override
            public void run() {
                boolean changed = false;
                for (DeviceRecord d : devices) {
                    if ("active".equals(d.status) && "timed".equals(d.mode) && d.remainingSeconds > 0) {
                        d.remainingSeconds--;
                        if (d.remainingSeconds == 0) d.status = "expired";
                        changed = true;
                    }
                }
                if (changed) renderDevices();
                handler.postDelayed(this, 1000L);
            }
        }, 1000L);
    }

    private void seedInitialDevices() {
        String localId = Settings.Secure.getString(getContentResolver(), Settings.Secure.ANDROID_ID);
        devices.add(new DeviceRecord("DEV-8841-A", "Samsung Galaxy A54", "pending", "all_time_off", 0));
        devices.add(new DeviceRecord("DEV-9210-B", "Redmi Note 13 Pro", "pending", "all_time_off", 0));
        devices.add(new DeviceRecord("DEV-3019-C", "Realme C55", "active", "timed", 54 * 60));
        devices.add(new DeviceRecord(localId != null ? localId : "DEV-LOCAL", "This Admin Phone", "active", "all_time_on", 0));
    }

    private void renderDevices() {
        int pending = 0, active = 0;
        for (DeviceRecord d : devices) {
            if ("pending".equals(d.status)) pending++;
            if ("active".equals(d.status)) active++;
        }
        tvSummary.setText("Total: " + devices.size() + "  ·  Pending: " + pending + "  ·  Running: " + active);

        listContainer.removeAllViews();
        for (final DeviceRecord d : devices) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setBackgroundColor(Color.parseColor("#111827"));
            row.setPadding(28, 22, 28, 22);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            );
            lp.setMargins(0, 0, 0, 14);
            row.setLayoutParams(lp);

            TextView title = new TextView(this);
            title.setText(d.name + "  [" + d.status.toUpperCase() + "]");
            title.setTextColor(Color.WHITE);
            title.setTextSize(15f);
            title.setOnClickListener(v -> showDeviceControlDialog(d));

            TextView sub = new TextView(this);
            sub.setText(d.id + "  ·  " + formatRemaining(d));
            sub.setTextColor("active".equals(d.status) ? Color.parseColor("#34D399")
                : "pending".equals(d.status) ? Color.parseColor("#FBBF24") : Color.parseColor("#F87171"));
            sub.setTextSize(12f);

            LinearLayout actions = new LinearLayout(this);
            actions.setOrientation(LinearLayout.HORIZONTAL);
            actions.setPadding(0, 12, 0, 0);

            if ("pending".equals(d.status)) {
                Button approve = makeBtn("APPROVE", "#16A34A", v -> {
                    d.status = "active";
                    d.mode = "timed";
                    d.remainingSeconds = 60 * 60;
                    renderDevices();
                });
                actions.addView(approve);
            }

            Button timerBtn = makeBtn("SET TIME (10m+)", "#0284C7", v -> showDeviceControlDialog(d));
            actions.addView(timerBtn);

            Button onBtn = makeBtn("ALL ON", "#059669", v -> {
                d.status = "active";
                d.mode = "all_time_on";
                d.remainingSeconds = 0;
                renderDevices();
            });
            actions.addView(onBtn);

            Button offBtn = makeBtn("OFF", "#DC2626", v -> {
                d.status = "blocked";
                d.mode = "all_time_off";
                d.remainingSeconds = 0;
                renderDevices();
            });
            actions.addView(offBtn);

            row.addView(title);
            row.addView(sub);
            row.addView(actions);
            listContainer.addView(row);
        }
    }

    private Button makeBtn(String label, String hexColor, android.view.View.OnClickListener listener) {
        Button b = new Button(this);
        b.setText(label);
        b.setTextSize(10f);
        b.setTextColor(Color.WHITE);
        b.setBackgroundTintList(android.content.res.ColorStateList.valueOf(Color.parseColor(hexColor)));
        b.setOnClickListener(listener);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
        );
        params.setMargins(0, 0, 10, 0);
        b.setLayoutParams(params);
        return b;
    }

    private void showDeviceControlDialog(final DeviceRecord d) {
        final EditText input = new EditText(this);
        input.setInputType(InputType.TYPE_CLASS_NUMBER);
        input.setHint("Minutes (Minimum 10)");
        input.setText("30");

        new AlertDialog.Builder(this)
            .setTitle(d.name + " — Timer Control")
            .setMessage("Enter minutes (min 10) or choose All-Time ON / OFF:")
            .setView(input)
            .setPositiveButton("Set Minutes", (dialog, which) -> {
                int mins = 10;
                try { mins = Math.max(10, Integer.parseInt(input.getText().toString().trim())); } catch (Exception ignored) {}
                d.status = "active";
                d.mode = "timed";
                d.remainingSeconds = mins * 60L;
                renderDevices();
            })
            .setNeutralButton("All-Time ON", (dialog, which) -> {
                d.status = "active";
                d.mode = "all_time_on";
                d.remainingSeconds = 0;
                renderDevices();
            })
            .setNegativeButton("All-Time OFF", (dialog, which) -> {
                d.status = "blocked";
                d.mode = "all_time_off";
                d.remainingSeconds = 0;
                renderDevices();
            })
            .show();
    }

    private String formatRemaining(DeviceRecord d) {
        if ("pending".equals(d.status)) return "Waiting for Approval";
        if ("blocked".equals(d.status) || "all_time_off".equals(d.mode)) return "All-Time OFF";
        if ("all_time_on".equals(d.mode)) return "All-Time ON";
        if ("expired".equals(d.status) || d.remainingSeconds <= 0) return "Expired";
        long h = d.remainingSeconds / 3600;
        long m = (d.remainingSeconds % 3600) / 60;
        long s = d.remainingSeconds % 60;
        return String.format("%02d:%02d:%02d left", h, m, s);
    }

    private void startTitleAnimation() {
        final int[] colors = new int[]{
            Color.parseColor("#38BDF8"), Color.parseColor("#34D399"),
            Color.parseColor("#FBBF24"), Color.parseColor("#F43F5E"),
            Color.parseColor("#38BDF8")
        };
        final Matrix m = new Matrix();
        tvAdminTitle.post(() -> {
            final LinearGradient g = new LinearGradient(0f, 0f, Math.max(tvAdminTitle.getWidth(), 480f), 0f, colors, null, Shader.TileMode.REPEAT);
            tvAdminTitle.getPaint().setShader(g);
            handler.post(new Runnable() {
                @Override public void run() {
                    shift += 12f;
                    m.setTranslate(shift, 0f);
                    g.setLocalMatrix(m);
                    tvAdminTitle.invalidate();
                    handler.postDelayed(this, 45L);
                }
            });
        });
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }
}
