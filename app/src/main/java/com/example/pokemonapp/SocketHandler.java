package com.example.pokemonapp;

import android.util.Log;

import org.json.JSONArray;

import io.socket.client.IO;
import io.socket.client.Socket;
import io.socket.emitter.Emitter;

public class SocketHandler {

    private static Socket socket;

    // Call this once with your server URL (e.g., "http://192.168.1.12:3000")
    public static void setSocket(String url) {
        try {
            socket = IO.socket(url);
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    public static Socket getSocket() {
        return socket;
    }

    // Attach listeners before connecting
    public static void establishConnection() {
        if (socket != null) {

            // Connected successfully
            socket.on(Socket.EVENT_CONNECT, args -> {
                Log.d("Socket", "Connected to server");
            });

            // Connection error
            socket.on(Socket.EVENT_CONNECT_ERROR, args -> {
                Log.e("Socket", "Connect error: " + args[0]);
            });

            socket.on(Socket.EVENT_DISCONNECT, args -> {
                Log.d("Socket", "Disconnected from server");
            });

            // Receive Pokémon list from server
            socket.on("pokemonList", args -> {
                if (args.length > 0) {
                    JSONArray pokemonArray = (JSONArray) args[0];
                    Log.d("PokemonList", pokemonArray.toString());
                } else {
                    Log.d("PokemonList", "Received empty list");
                }
            });

            // Connect to server
            socket.connect();
        }
    }

    public static void closeConnection() {
        if (socket != null) {
            socket.disconnect();
        }
    }
}
