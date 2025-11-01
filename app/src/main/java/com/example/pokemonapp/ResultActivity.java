package com.example.pokemonapp;

import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.view.View;
import android.widget.TextView;
import androidx.appcompat.app.AppCompatActivity;
import androidx.cardview.widget.CardView;

import com.example.pokemonapp.BattleActivity;
import com.google.android.material.button.MaterialButton;

/**
 * ResultActivity handles the display of the battle outcome (Win or Loss).
 * It receives the outcome via Intent and plays a card/letter reveal animation.
 */
public class ResultActivity extends AppCompatActivity {

    public static final String EXTRA_BATTLE_OUTCOME = "com.example.game.BATTLE_OUTCOME";
    private static final long ANIMATION_DURATION = 800; // Animation time in milliseconds

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_result);

        // Hide the status bar for a more immersive experience
        getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
        );

        // 1. Get Views
        TextView tvTitle = findViewById(R.id.tvResultTitle);
        TextView tvSubtitle = findViewById(R.id.tvResultSubtitle);
        TextView tvReward = findViewById(R.id.tvReward);
        CardView resultCard = findViewById(R.id.resultCard);
        MaterialButton btnAction = findViewById(R.id.btnAction);

        // 2. Process Intent Data
        Intent intent = getIntent();
        boolean isWin = intent.getBooleanExtra(EXTRA_BATTLE_OUTCOME, false);

        // 3. Setup UI based on Outcome
        if (isWin) {
            tvTitle.setText("VICTORY ACHIEVED!");
            tvSubtitle.setText("The enemy has been defeated. Well fought!");
            btnAction.setText("CONTINUE CAMPAIGN");
            // Highlight win colors
            tvTitle.setTextColor(Color.parseColor("#4CAF50")); // Green
            btnAction.setBackgroundColor(Color.parseColor("#4CAF50"));
        } else {
            tvTitle.setText("DEFEATED");
            tvSubtitle.setText("Your forces were overwhelmed. Better luck next time.");
            tvReward.setText("-5 HP Penalty"); // A mock penalty
            btnAction.setText("RESTART BATTLE");
            // Highlight loss colors
            tvTitle.setTextColor(Color.parseColor("#F44336")); // Red
            btnAction.setBackgroundColor(Color.parseColor("#F44336"));
        }

        // 4. Set Button Listener
        btnAction.setOnClickListener(v -> {
            // This is a simple restart/continue.
            // We'll just return to the BattleActivity, potentially triggering a reset logic there.
            Intent restartIntent = new Intent(ResultActivity.this, BattleActivity.class);

            // Flags to clear the stack and start fresh
            restartIntent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(restartIntent);
            finish();
        });

        // 5. Run Animation (Card Reveal and Letter Fade-in)
        animateResultScreen(resultCard, tvReward, btnAction);
    }

    /**
     * Animates the result screen with a card slide-up/fade-in effect.
     */
    private void animateResultScreen(CardView card, TextView rewardText, MaterialButton button) {
        // 1. Card Animation (Slide up and fade in)
        card.animate()
                .alpha(1.0f) // Fade in
                .translationY(0f) // Slide up to original position (0dp translation)
                .setDuration(ANIMATION_DURATION)
                .setInterpolator(new android.view.animation.DecelerateInterpolator())
                .withEndAction(() -> {
                    // 2. Reward Text/Letter Animation (After card is revealed)
                    rewardText.animate()
                            .alpha(1.0f)
                            .translationX(0f)
                            .setDuration(500)
                            .setInterpolator(new android.view.animation.AccelerateDecelerateInterpolator())
                            .start();

                    // 3. Button Animation (After card is revealed)
                    button.animate()
                            .alpha(1.0f)
                            .setDuration(500)
                            .setStartDelay(200) // Delay the button slightly for focus
                            .start();
                })
                .start();
    }
}