package com.example.pokemonapp;

import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import android.content.Intent;
import android.os.Bundle;
import android.util.Log;
import android.widget.Button;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;

import io.socket.client.Socket;
import io.socket.emitter.Emitter;

public class MainActivity extends AppCompatActivity {

    private Socket mSocket;
    private RecyclerView rvPokemon;
    private Button btnConfirm;
    private PokemonAdapter adapter;
    private ArrayList<JSONObject> pokemonArrayList = new ArrayList<>();
    private String battleMode = "single";
    private String username;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        Intent incomingIntent = getIntent();
        if (incomingIntent != null) {
            battleMode = incomingIntent.getStringExtra("mode");
            username = incomingIntent.getStringExtra("username");
        }
        if (username == null) username = "Player";

        String serverUrl = "http://192.168.1.86:3000";

        SocketHandler.setSocket(serverUrl);
        SocketHandler.establishConnection();
        mSocket = SocketHandler.getSocket();

        mSocket.on(Socket.EVENT_CONNECT, new Emitter.Listener() {
            @Override
            public void call(Object... args) {
                // Show the connection is working
                Log.d("Socket", "Connected to server");
            }
        });

        rvPokemon = findViewById(R.id.rvPokemon);
        btnConfirm = findViewById(R.id.btnConfirm);

        adapter = new PokemonAdapter(pokemonArrayList);
        rvPokemon.setLayoutManager(new GridLayoutManager(this, 2));
        rvPokemon.setAdapter(adapter);

        // Confirm button
        btnConfirm.setOnClickListener(v -> {
            ArrayList<JSONObject> selected = adapter.getSelectedPokemon();
            if (selected.size() != 3) {
                Toast.makeText(MainActivity.this, "Select exactly 3 Pokémon", Toast.LENGTH_SHORT).show();
                return;
            }

            // Convert ArrayList<JSONObject> to a single JSON String
            JSONArray selectedArray = new JSONArray();
            for (JSONObject p : selected) {
                selectedArray.put(p);
            }

            try {
                JSONObject data = new JSONObject();
                data.put("playerTeam", selectedArray);
                data.put("mode", battleMode);
                data.put("username", username);
                mSocket.emit("startBattle", data);

                // For multiplayer, we go to BattleActivity immediately after sending the team.
                // The server will hold the battle until a match is found.
                // For single, the server immediately returns a state update,
                // but we transition here for consistency.
                Intent i = new Intent(MainActivity.this, BattleActivity.class);
                i.putExtra("selectedPokemon", selectedArray.toString()); // Pass the team
                i.putExtra("mode", battleMode); // Pass the mode
                i.putExtra("username", username); // Pass the username
                startActivity(i);

            } catch (JSONException e) {
                Log.e("MainActivity", "Error creating startBattle data: " + e.getMessage());
            }
        });


        mSocket.on("pokemonList", new Emitter.Listener() {
            @Override
            public void call(Object... args) {
                if (args.length > 0) {
                    JSONArray jsonArray = (JSONArray) args[0];
                    pokemonArrayList.clear();
                    for (int i = 0; i < jsonArray.length(); i++) {
                        // Use try-catch or safe-guard the JSONObject access
                        JSONObject pokemon = jsonArray.optJSONObject(i);
                        if (pokemon != null) {
                            pokemonArrayList.add(pokemon);
                        }
                    }
                    runOnUiThread(() -> adapter.notifyDataSetChanged());
                }
            }
        });

        mSocket.on("battleResults", new Emitter.Listener() {
            @Override
            public void call(Object... args) {
                if (args.length > 0) {
                    JSONObject result = (JSONObject) args[0];
                    runOnUiThread(() -> {
                        try {
                            String summary = "Battles: " + result.getInt("battles") +
                                    "\nWins: " + result.getInt("wins") +
                                    "\nLosses: " + result.getInt("losses") +
                                    "\nResult: " + result.getString("result");
                            Toast.makeText(MainActivity.this, summary, Toast.LENGTH_LONG).show();
                        } catch (Exception e) {
                            e.printStackTrace();
                        }
                    });
                }
            }
        });
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        // SocketHandler.closeConnection() will be called here
        // If you want the connection to persist for multiplayer, you might adjust this
        SocketHandler.closeConnection();
    }
}