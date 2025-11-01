package com.example.pokemonapp;

import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.view.View; // Import View for the SKIP button
import android.widget.Button;
import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;

import androidx.appcompat.app.AppCompatActivity;

import com.airbnb.lottie.LottieAnimationView;

public class SplashActivity extends AppCompatActivity {

    // Removed MAX_SPLASH_MS and the Handler's postDelayed.
    // The animation will now only end when Lottie's listener fires.

    private LottieAnimationView lottie;
    private Button btnSkip;
    private boolean moved = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // Set the activity to use the full screen by making it immersive
        // This is often done by setting a no-title/fullscreen theme in the Manifest/styles,
        // but we can ensure it here as well. For modern Android, window insets are complex,
        // but setting a suitable theme and making the view match_parent usually works.
        setContentView(R.layout.activity_splash);

        lottie = findViewById(R.id.lottieIntro);
        btnSkip = findViewById(R.id.btnSkip);

        lottie.setAnimation(R.raw.intro_animation);
        lottie.playAnimation();

        // Proceed to next activity when animation finishes
        lottie.addAnimatorListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                // Ensure this transition happens only once
                lottie.post(SplashActivity.this::proceedToMain);
            }
        });

        // Skip button: allows immediate transition
        btnSkip.setOnClickListener(v -> proceedToMain());
    }

    private synchronized void proceedToMain() {
        if (moved) return;
        moved = true;

        Intent i = new Intent(SplashActivity.this, MainMenuActivity.class);
        startActivity(i);
        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
        finish();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        // Removed handler cleanup as the handler is no longer used for delayed tasks.
    }
}