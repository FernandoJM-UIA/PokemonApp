package com.example.pokemonapp;

import org.json.JSONException;
import org.json.JSONObject;
import org.json.JSONArray;

/**
 * Manages the current battle state received from the server.
 */
public class BattleStateManager {
    private JSONObject battleState;

    private static final String PLAYER_ENERGY_KEY = "playerEnergy";

    public void updateState(JSONObject newState) {
        this.battleState = newState;
    }

    public JSONObject getCurrentState() {
        return battleState;
    }

    public int getPlayerEnergy() {
        if (battleState != null) {
            return battleState.optInt(PLAYER_ENERGY_KEY, 0);
        }
        return 0;
    }

    public JSONArray getPlayerTeam() {
        if (battleState != null) {
            return battleState.optJSONArray("playerTeam");
        }
        return new JSONArray();
    }

    public int getPlayerActiveIndex() {
        if (battleState != null) {
            return battleState.optInt("playerActiveIndex", 0);
        }
        return 0;
    }

    public int getOpponentActiveIndex() {
        if (battleState != null) {
            // NOTE: Ensure "opponentActiveIndex" is the exact key used by the server
            return battleState.optInt("opponentActiveIndex", 0);
        }
        return 0;
    }
}