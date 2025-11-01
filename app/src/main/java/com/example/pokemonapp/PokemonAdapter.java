package com.example.pokemonapp;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckBox;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide; // <<<< NEW IMPORT >>>>

import org.json.JSONObject;

import java.util.ArrayList;

public class PokemonAdapter extends RecyclerView.Adapter<PokemonAdapter.PokemonViewHolder> {

    private final ArrayList<JSONObject> pokemonList;
    private final ArrayList<JSONObject> selectedPokemon;
    private static final int MAX_SELECTION = 3;

    public PokemonAdapter(ArrayList<JSONObject> pokemonList) {
        this.pokemonList = pokemonList;
        this.selectedPokemon = new ArrayList<>();
    }

    public ArrayList<JSONObject> getSelectedPokemon() {
        return selectedPokemon;
    }

    @NonNull
    @Override
    public PokemonViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View v = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.pokemon_item, parent, false);
        return new PokemonViewHolder(v);
    }

    @Override
    public void onBindViewHolder(@NonNull PokemonViewHolder holder, int position) {
        JSONObject pokemon = pokemonList.get(position);

        String name = pokemon.optString("name", "Unknown");
        int id = pokemon.optInt("id", -1);
        String imageUrl = pokemon.optString("imageUrl", null); // Get the new image URL

        // Set Text
        holder.tvId.setText(String.format("#%03d", id)); // Formats ID as #001
        holder.tvName.setText(name.toUpperCase());

        // Load Image using Glide
        if (imageUrl != null) {
            Glide.with(holder.itemView.getContext())
                    .load(imageUrl)
                    .placeholder(R.drawable.ic_launcher_background) // Add a placeholder drawable
                    .into(holder.ivImage);
        }

        // Set the selection state visually
        boolean isSelected = selectedPokemon.contains(pokemon);
        holder.cbSelect.setChecked(isSelected); // Keep checkbox state updated

        // Update the background drawable state based on selection
        holder.cardContainer.setSelected(isSelected);

        // Handle Card Click (for selection/deselection)
        holder.itemView.setOnClickListener(v -> {
            if (selectedPokemon.contains(pokemon)) {
                // Deselect
                selectedPokemon.remove(pokemon);
                holder.cbSelect.setChecked(false);
                holder.cardContainer.setSelected(false);
            } else if (selectedPokemon.size() < MAX_SELECTION) {
                // Select
                selectedPokemon.add(pokemon);
                holder.cbSelect.setChecked(true);
                holder.cardContainer.setSelected(true);
            } else {
                // Too many selected
                Toast.makeText(holder.itemView.getContext(), "Select exactly 3 Pokémon!", Toast.LENGTH_SHORT).show();
            }
        });
    }

    @Override
    public int getItemCount() {
        return pokemonList.size();
    }

    static class PokemonViewHolder extends RecyclerView.ViewHolder {
        TextView tvName;
        TextView tvId;
        ImageView ivImage; // <<<< NEW VARIABLE >>>>
        CheckBox cbSelect;
        LinearLayout cardContainer; // <<<< NEW VARIABLE >>>>

        public PokemonViewHolder(@NonNull View itemView) {
            super(itemView);
            tvId = itemView.findViewById(R.id.tvPokemonId);
            tvName = itemView.findViewById(R.id.tvPokemonName);
            ivImage = itemView.findViewById(R.id.ivPokemonImage); // <<<< FIND NEW VIEW >>>>
            cbSelect = itemView.findViewById(R.id.cbSelect);
            cardContainer = itemView.findViewById(R.id.card_container); // <<<< FIND NEW VIEW >>>>
        }
    }
}