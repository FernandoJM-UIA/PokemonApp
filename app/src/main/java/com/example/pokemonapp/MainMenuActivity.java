package com.example.pokemonapp;

import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.view.animation.Animation;
import android.view.animation.AnimationUtils;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

public class MainMenuActivity extends AppCompatActivity {

    private ImageView ivHeaderLogo; // New variable for the logo
    private EditText etUsername;
    private Button btnSingle, btnMulti;
    private ImageButton btnExit;
    private SharedPreferences prefs;
    private static final String PREFS = "prefs";
    private static final String KEY_USERNAME = "username";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main_menu);

        prefs = getSharedPreferences(PREFS, MODE_PRIVATE);

        ivHeaderLogo = findViewById(R.id.ivHeaderLogo);
        etUsername = findViewById(R.id.etUsername);
        btnSingle = findViewById(R.id.btnSingle);
        btnMulti = findViewById(R.id.btnMulti);
        btnExit = findViewById(R.id.btnExit);

        // --- Logo Animation Start ---
        // Load the slide_down animation
        Animation slideDown = AnimationUtils.loadAnimation(this, R.anim.slide_down);
        // Apply the animation to the logo
        ivHeaderLogo.startAnimation(slideDown);
        // --- Logo Animation End ---

        // Load saved username
        etUsername.setText(prefs.getString(KEY_USERNAME, ""));

        // Load the exit animation
        final Animation scaleFadeOut = AnimationUtils.loadAnimation(this, R.anim.scale_fade_out);

        // Removed generic exitAnimationListener here

        btnSingle.setOnClickListener(v -> {
            String username = etUsername.getText().toString().trim();
            if (username.isEmpty()) {
                Toast.makeText(this, "Please enter a username.", Toast.LENGTH_SHORT).show();
                return;
            }
            // Save username
            prefs.edit().putString(KEY_USERNAME, username).apply();

            final Intent i = new Intent(MainMenuActivity.this, MainActivity.class);
            i.putExtra("mode", "single");
            i.putExtra("username", username);

            // ⭐ CRITICAL FIX: Set the listener dynamically to carry the correct 'i' Intent
            scaleFadeOut.setAnimationListener(new Animation.AnimationListener() {
                @Override
                public void onAnimationEnd(Animation animation) {
                    startActivity(i); // <-- Uses the specific Intent 'i' with mode/username
                }
                @Override public void onAnimationRepeat(Animation animation) {}
                @Override public void onAnimationStart(Animation animation) {
                    btnSingle.setEnabled(false);
                    btnMulti.setEnabled(false);
                }
            });
            ivHeaderLogo.startAnimation(scaleFadeOut);
        });

        btnMulti.setOnClickListener(v -> {
            String username = etUsername.getText().toString().trim();
            if (username.isEmpty()) {
                Toast.makeText(this, "Please enter a username.", Toast.LENGTH_SHORT).show();
                return;
            }
            // Save username
            prefs.edit().putString(KEY_USERNAME, username).apply();

            final Intent i = new Intent(MainMenuActivity.this, MainActivity.class);
            i.putExtra("mode", "multi");
            i.putExtra("username", username);

            // ⭐ CRITICAL FIX: Set the listener dynamically to carry the correct 'i' Intent
            scaleFadeOut.setAnimationListener(new Animation.AnimationListener() {
                @Override
                public void onAnimationEnd(Animation animation) {
                    startActivity(i); // <-- Uses the specific Intent 'i' with mode/username
                }
                @Override public void onAnimationRepeat(Animation animation) {}
                @Override public void onAnimationStart(Animation animation) {
                    btnSingle.setEnabled(false);
                    btnMulti.setEnabled(false);
                }
            });
            ivHeaderLogo.startAnimation(scaleFadeOut);
        });

        btnExit.setOnClickListener(v -> {
            new AlertDialog.Builder(this)
                    .setTitle("Exit")
                    .setMessage("Do you want to exit the app?")
                    .setPositiveButton("Exit", (dialog, which) -> finishAffinity())
                    .setNegativeButton("Cancel", null)
                    .show();
        });
    }
}