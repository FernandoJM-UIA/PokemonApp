package com.example.pokemonapp;

import android.graphics.Color;
import android.util.Log;
import android.view.View;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;

import com.bumptech.glide.Glide;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

// Renamed and moved from Inner Class
public class BattlePokemonViewHolder {
    public ImageView ivImage;
    public TextView tvName;
    public TextView tvHPValue;
    public ProgressBar pbHPBar;

    // PHYSICAL Stats
    public TextView tvAttackStat;
    public ProgressBar pbAttackBar;
    public TextView tvDefenseStat;
    public ProgressBar pbDefenseBar;

    // ENERGY and SPECIAL Stats
    public TextView tvEnergyValue;
    public ProgressBar pbEnergyBar;
    public TextView tvSpAttackStat;
    public ProgressBar pbSpAttackBar;
    public TextView tvSpDefenseStat;
    public ProgressBar pbSpDefenseBar;

    private static final int MAX_STAT_VALUE = 200;
    private static final int MAX_ENERGY_VALUE = 5;

    public BattlePokemonViewHolder(View cardView) {
        ivImage = cardView.findViewById(R.id.ivBattleImage);
        tvName = cardView.findViewById(R.id.tvBattleName);
        tvHPValue = cardView.findViewById(R.id.tvHPValue);
        pbHPBar = cardView.findViewById(R.id.pbHPBar);

        tvAttackStat = cardView.findViewById(R.id.tvAttackStat);
        pbAttackBar = cardView.findViewById(R.id.pbAttackBar);
        tvDefenseStat = cardView.findViewById(R.id.tvDefenseStat);
        pbDefenseBar = cardView.findViewById(R.id.pbDefenseBar);

        tvEnergyValue = cardView.findViewById(R.id.tvEnergyValue);
        pbEnergyBar = cardView.findViewById(R.id.pbEnergyBar);
        tvSpAttackStat = cardView.findViewById(R.id.tvSpAttackStat);
        pbSpAttackBar = cardView.findViewById(R.id.pbSpAttackBar);
        tvSpDefenseStat = cardView.findViewById(R.id.tvSpDefenseStat);
        pbSpDefenseBar = cardView.findViewById(R.id.pbSpDefenseBar);

        pbAttackBar.setMax(MAX_STAT_VALUE);
        pbDefenseBar.setMax(MAX_STAT_VALUE);
        pbSpAttackBar.setMax(MAX_STAT_VALUE);
        pbSpDefenseBar.setMax(MAX_STAT_VALUE);
        pbEnergyBar.setMax(MAX_ENERGY_VALUE);

        // Prevent show placeholder
        tvName.setText("");
        tvHPValue.setText("");
        tvEnergyValue.setText("");
        tvAttackStat.setText("");
        tvDefenseStat.setText("");
        tvSpAttackStat.setText("");
        tvSpDefenseStat.setText("");
        ivImage.setImageResource(android.R.color.transparent);
    }

    /**
     * Updates the card UI with Pokémon data and battle state.
     * @param pokemonData The single Pokémon JSON object from the team array.
     * @param isActive True if this Pokémon is currently active.
     * @param battleState The entire battle state object (for energy).
     */
    public void update(JSONObject pokemonData, boolean isActive, JSONObject battleState) {
        try {
            show();
            // We get the card view here in case it was hidden, which is better than using getRootView()
            View cardView = ivImage.getParent() instanceof View ? (View) ivImage.getParent() : null;
            if (cardView == null) {
                // If we can't get the parent view (e.g., if you are passing the root view directly),
                // use a placeholder. This shouldn't happen if the card is a standard layout.
                Log.w("BattleViewHolder", "Could not determine cardView parent for visual effects.");
            }

            // Determine the energy (this logic is correct)
            int currentEnergy = isActive ? battleState.optInt("playerEnergy", 0) : battleState.optInt("opponentEnergy", 0);

            // Parse stats from array to a map-like JSON object for easy lookup
            // This call was where the error was originating
            JSONObject statsMap = getStatsMap(pokemonData.getJSONArray("stats"));

            tvName.setText(pokemonData.getString("name").toUpperCase());
            Glide.with(ivImage.getContext()).load(pokemonData.getString("imageUrl")).into(ivImage);

            int maxHP = pokemonData.optInt("maxHP");
            int currentHP = pokemonData.optInt("currentHP");

            // HP Logic
            pbHPBar.setMax(maxHP);
            pbHPBar.setProgress(currentHP);
            tvHPValue.setText(currentHP + "/" + maxHP);

            if (currentHP <= 0) {
                tvName.setTextColor(Color.parseColor("#CCCCCC"));
                if (cardView != null) cardView.setAlpha(0.5f);
                tvHPValue.setText("FAINTED");
            } else if (isActive) {
                tvName.setTextColor(Color.parseColor("#FFD700"));
                if (cardView != null) cardView.setAlpha(1.0f);
            } else {
                tvName.setTextColor(Color.WHITE);
                if (cardView != null) cardView.setAlpha(0.8f);
            }

            // Energy Logic
            pbEnergyBar.setProgress(Math.min(currentEnergy, MAX_ENERGY_VALUE));
            tvEnergyValue.setText("E: " + currentEnergy);

            // Stat Logic
            // The JSON key names are used directly from the state (e.g., "attack", "special-attack")
            int atk = statsMap.optInt("attack", 0);
            int def = statsMap.optInt("defense", 0);
            int spatk = statsMap.optInt("special-attack", 0);
            int spdef = statsMap.optInt("special-defense", 0);

            tvAttackStat.setText("ATK: " + atk);
            pbAttackBar.setProgress(Math.min(atk, MAX_STAT_VALUE));

            tvDefenseStat.setText("DEF: " + def);
            pbDefenseBar.setProgress(Math.min(def, MAX_STAT_VALUE));

            tvSpAttackStat.setText("Sp.ATK: " + spatk);
            pbSpAttackBar.setProgress(Math.min(spatk, MAX_STAT_VALUE));

            tvSpDefenseStat.setText("Sp.DEF: " + spdef);
            pbSpDefenseBar.setProgress(Math.min(spdef, MAX_STAT_VALUE));

        } catch (Exception e) {
            Log.e("BattleViewHolder", "Error updating card: " + e.getMessage(), e);
        }
    }

    public void show() {
        View cardView = ivImage.getParent() instanceof View ? (View) ivImage.getParent() : ivImage.getRootView();
        if (cardView != null) {
            cardView.setVisibility(View.VISIBLE);
        }
    }

    public void hide() {
        View cardView = ivImage.getParent() instanceof View ? (View) ivImage.getParent() : ivImage.getRootView();
        if (cardView != null) {
            cardView.setVisibility(View.INVISIBLE);
        }
    }

    /**
     * Converts the stat array into a JSONObject for easy lookup by stat name.
     * @param statsArray The "stats" JSONArray from the Pokémon data.
     * @return A JSONObject mapping stat name (String) to base value (Integer).
     * @throws JSONException if parsing fails.
     */
    private JSONObject getStatsMap(JSONArray statsArray) throws JSONException {
        JSONObject map = new JSONObject();
        for (int i = 0; i < statsArray.length(); i++) {
            JSONObject statEntry = statsArray.getJSONObject(i);

            // ⭐ FIX: Directly read "name" and "base" from the statEntry object
            String statName = statEntry.getString("name");
            int baseValue = statEntry.getInt("base");

            // We don't need the complex remapping for special stats anymore,
            // as the server data already uses "special-attack" and "special-defense"
            map.put(statName, baseValue);
        }
        return map;
    }
}