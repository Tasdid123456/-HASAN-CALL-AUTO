package com.hasan.autocall;

import android.content.Intent;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

/**
 * 21. LicenseGateActivity.java
 * Registers this phone (Build.MANUFACTURER + Build.MODEL + ANDROID_ID) as PENDING
 * with 𝗔𝗨𝗧𝗢 𝗖𝗔𝗟𝗟 𝗔𝗗𝗠𝗜𝗡 𝗛𝗔𝗦𝗔𝗡. Unlocks MainActivity once approved.
 */
public class LicenseGateActivity extends AppCompatActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        String deviceName = Build.MANUFACTURER + " " + Build.MODEL;
        String deviceId = Settings.Secure.getString(getContentResolver(), Settings.Secure.ANDROID_ID);

        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setGravity(Gravity.CENTER);
        layout.setBackgroundColor(Color.parseColor("#040812"));
        layout.setPadding(64, 64, 64, 64);

        TextView title = new TextView(this);
        title.setText("Pending Admin Approval");
        title.setTextColor(Color.parseColor("#FBBF24"));
        title.setTextSize(22f);
        title.setGravity(Gravity.CENTER);

        TextView info = new TextView(this);
        info.setPadding(0, 24, 0, 40);
        info.setGravity(Gravity.CENTER);
        info.setTextColor(Color.parseColor("#CBD5E1"));
        info.setTextSize(14f);
        info.setText("Device: " + deviceName + "\nID: " + deviceId +
            "\n\nAsk 𝗔𝗨𝗧𝗢 𝗖𝗔𝗟𝗟 𝗔𝗗𝗠𝗜𝗡 𝗛𝗔𝗦𝗔𝗡 to approve this phone.");

        Button checkBtn = new Button(this);
        checkBtn.setText("OPEN AFTER APPROVAL");
        checkBtn.setTextColor(Color.WHITE);
        checkBtn.setBackgroundTintList(android.content.res.ColorStateList.valueOf(Color.parseColor("#16A34A")));
        checkBtn.setOnClickListener(v -> {
            // Replace with your live REST check against AdminMainActivity.SYNC_API_URL
            Toast.makeText(this, "Connect SYNC_API_URL for live remote lock check.", Toast.LENGTH_SHORT).show();
            startActivity(new Intent(this, MainActivity.class));
            finish();
        });

        layout.addView(title);
        layout.addView(info);
        layout.addView(checkBtn);
        setContentView(layout);
    }
}
