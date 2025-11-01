package com.example.pokemonapp;

import androidx.appcompat.app.AppCompatActivity;
import androidx.constraintlayout.widget.ConstraintLayout;

import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.os.Bundle;
import android.util.Log;
import android.util.TypedValue;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.HashMap;
import java.util.Map;

import io.socket.client.Socket;
import io.socket.emitter.Emitter;

public class BattleActivity extends AppCompatActivity {

    private Socket mSocket;
    // Assuming BattleStateManager is defined elsewhere and handles team/energy data
    private BattleStateManager stateManager = new BattleStateManager();

    // UI Containers
    private ConstraintLayout opponentTeamContainer;
    private ConstraintLayout myTeamContainer;
    private LinearLayout primaryAttackMenu;
    private LinearLayout classSelectMenu;
    private Button btnClassPhysical;
    private Button btnClassSpecial;
    private TextView tvBattleLog;
    private Button btnSwitchPokemon;
    private Map<String, Button> energyAttackButtons = new HashMap<>();

    // --- ID References for the six card placeholders ---
    private final int OPPONENT_ACTIVE_ID = R.id.opponent_active_card_placeholder;
    private final int OPPONENT_RESERVE1_ID = R.id.opponent_reserve_1_card_placeholder;
    private final int OPPONENT_RESERVE2_ID = R.id.opponent_reserve_2_card_placeholder;

    private final int PLAYER_ACTIVE_ID = R.id.player_active_card_placeholder;
    private final int PLAYER_RESERVE1_ID = R.id.player_reserve_1_card_placeholder;
    private final int PLAYER_RESERVE2_ID = R.id.player_reserve_2_card_placeholder;
    private static final int POKEMON_INDEX_TAG_KEY = 0x7F080000; //  Unique ID
    // --- END ID REFERENCES ---

    private TextView tvBattleHeader;
    private SharedPreferences prefs;
    private static final String PREFS = "prefs";
    private static final String KEY_USERNAME = "username";

    // Map to hold references to the UI card views for dynamic updates
    private Map<Integer, BattlePokemonViewHolder> cardViewMap = new HashMap<>();
    private Map<Integer, View> cardRootViewMap = new HashMap<>();

    // --- BATTLE STATE MANAGEMENT ---
    private enum BattleState {
        CHOOSE_ACTION,
        CHOOSE_CLASS,
        CHOOSE_TARGET,
        CHOOSE_SWITCH,
        WAIT_FOR_SERVER
    }
    private BattleState currentState = BattleState.WAIT_FOR_SERVER;

    // Flag to prevent multiple switches in one turn
    private boolean hasSwitchedThisTurn = false;

    // Variables to hold the current attack choice
    private String selectedAttackType = "";
    private String selectedAttackClass = "";
    // --- END BATTLE STATE MANAGEMENT ---
    private String battleMode;
    private boolean isMultiplayer = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_battle);

        // 1. Initialize Socket and UI elements
        mSocket = SocketHandler.getSocket();

        // Handle username
        prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        tvBattleHeader = findViewById(R.id.tvBattleHeader);


        // Retrieve username saved in MainMenu Activity
        String username = getIntent().getStringExtra("username");
        battleMode = getIntent().getStringExtra("mode");
        if (username == null) username = prefs.getString(KEY_USERNAME, "Player");
        if (battleMode == null) battleMode = "single";
        isMultiplayer = battleMode.equals("multi");

        // Initial header text
        tvBattleHeader.setText(username + (isMultiplayer ? " vs P2 (Waiting...)" : " vs CPU"));

        opponentTeamContainer = findViewById(R.id.opponent_team_container);
        myTeamContainer = findViewById(R.id.my_team_container);
        tvBattleLog = findViewById(R.id.tvBattleLog);

        LinearLayout attackMenuContainer = findViewById(R.id.attack_menu_container);
        if (attackMenuContainer != null) {
            primaryAttackMenu = findViewById(R.id.primary_attack_menu);
            classSelectMenu = findViewById(R.id.class_select_menu);
            btnClassPhysical = findViewById(R.id.btnClassPhysical);
            btnClassSpecial = findViewById(R.id.btnClassSpecial);
            btnSwitchPokemon = findViewById(R.id.btnSwitchPokemon);

            setupAttackButtons();
            btnClassPhysical.setOnClickListener(v -> handleClassSelection("Physical"));
            btnClassSpecial.setOnClickListener(v -> handleClassSelection("Special"));
            btnSwitchPokemon.setOnClickListener(v -> transitionToChooseSwitch());
        }

        // 2. Setup Card Views and Click Listeners
        setupCardViews();

        View opponentActiveCardView = cardRootViewMap.get(OPPONENT_ACTIVE_ID);
        if (opponentActiveCardView != null) {
            // Note: The actual click handler will perform state checks
            opponentActiveCardView.setOnClickListener(v -> handleOpponentCardClick(stateManager.getOpponentActiveIndex()));
        } else {
            Log.e("BattleActivity", "Failed to find opponent active card view for click listener.");
        }

        // Ensure initial player cards are NOT clickable until switch is chosen
        updatePlayerCardClickability(false);
        // Initial UI state is set by the state update from the server (handled below)


        // 3. Start Battle Setup
        String selectedPokemonJson = getIntent().getStringExtra("selectedPokemon");
        if (selectedPokemonJson == null || selectedPokemonJson.isEmpty()) {
            Log.e("BattleActivity", "Intent Extra 'selectedPokemon' is missing or empty.");
            Toast.makeText(this, "No team selection returned. Returning.", Toast.LENGTH_LONG).show();
            finish();
            return; // Added return here for safety
        }

        // 4. Socket Listeners
        mSocket.on("battleStateUpdate", onBattleStateUpdate);
        mSocket.on("battleEnd", onBattleEnd);
        mSocket.on("matchmakingUpdate", onMatchmakingUpdate);

        // ⭐ CRITICAL FIX 1: Set a loading state immediately based on mode.
        // This prevents the screen from being blank before the first server message arrives.
        if (tvBattleLog != null) {
            tvBattleLog.setText(isMultiplayer ? "Waiting for opponent..." : "Waiting for server to start game...");
        }

        updateUI();
    }

    private final Emitter.Listener onMatchmakingUpdate = args -> {
        if (args.length > 0) {
            JSONObject data = (JSONObject) args[0];
            runOnUiThread(() -> {
                String log = data.optString("log", "Looking for opponent...");
                if (tvBattleLog != null) {
                    tvBattleLog.setText(log);
                }
                // Update header while waiting
                tvBattleHeader.setText(prefs.getString(KEY_USERNAME, "Player") + " vs P2 (Matchmaking...)");
                // Keep the UI in a waiting state
                currentState = BattleState.WAIT_FOR_SERVER;
                updateUI();
            });
        }
    };
    private void setupAttackButtons() {
        if (primaryAttackMenu == null) return;

        createAttackButton("ATK Std (P)", "Standard", "Physical");
        createAttackButton("Sp.ATK Std (S)", "Standard", "Special");
        createAttackButton("POWER x2 (E-2)", "Power", null);
        createAttackButton("AoE (E-3)", "AoE", null);
    }

    private void createAttackButton(String label, String type, String fixedClass) {
        Button btn = new com.google.android.material.button.MaterialButton(this);
        btn.setText(label);

        // 1. Calculate the desired fixed height in pixels
        int buttonHeightDp = 50; // Set a specific height, e.g., 50dp
        int buttonHeightPx = (int) TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, buttonHeightDp, getResources().getDisplayMetrics());

        // 2. Set the LayoutParams with the calculated fixed height in pixels
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                0, buttonHeightPx, 1.0f);

        int margin = 3;
        params.setMargins(margin, margin, margin, margin);
        btn.setLayoutParams(params);

        // 3. Set standard padding in DP for all buttons
        int horizontalPaddingDp = 16;
        int horizontalPaddingPx = (int) TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, horizontalPaddingDp, getResources().getDisplayMetrics());
        // We can use a small vertical padding now, as the height is fixed
        int verticalPaddingDp = 6;
        int verticalPaddingPx = (int) TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, verticalPaddingDp, getResources().getDisplayMetrics());

        btn.setPadding(horizontalPaddingPx, verticalPaddingPx, horizontalPaddingPx, verticalPaddingPx);

        // Border radius
        int radiusDp = 8;
        int radiusPx = (int) TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, radiusDp, getResources().getDisplayMetrics());
        ((com.google.android.material.button.MaterialButton) btn).setCornerRadius(radiusPx);

        btn.setOnClickListener(v -> handleAttackSelection(type, fixedClass));

        if(type.equals("Power") || type.equals("AoE")){
            btn.setBackgroundResource(R.drawable.btn_energy_charge_bg);
            btn.setTextColor(Color.WHITE);
            energyAttackButtons.put(type, btn);

            // Keep a smaller padding for the energy buttons, but their overall height remains 50dp
            int energyPaddingVertical = (int) (3 * getResources().getDisplayMetrics().density);
            int energyPaddingHorizontal = (int) (4 * getResources().getDisplayMetrics().density);

            btn.setPadding(energyPaddingHorizontal, energyPaddingVertical, energyPaddingHorizontal, energyPaddingVertical);
        }
        primaryAttackMenu.addView(btn);
    }

    /**
     * Updates the visual charge state of power and Aoe Attack buttons based on player energy
     */
    private void updateEnergyAttackButtons() {
        int currentEnergy = stateManager.getPlayerEnergy();

        // Loop through Power and AoE
        updateSingleEnergyButton("Power", 2, currentEnergy);
        updateSingleEnergyButton("AoE", 3, currentEnergy);
    }


    private void updateSingleEnergyButton(String type, int cost, int currentEnergy) {
        Button btn = energyAttackButtons.get(type);
        if (btn == null) return;

        // 1. Calculate Charge Level (0 to 10000 for Drawable.setLevel)
        float chargeFraction = Math.min(1.0f, (float) currentEnergy / cost);
        int level = (int) (chargeFraction * 10000); // Level is 0 to 10000

        // 2. Determine Color and Enable State
        boolean isCharged = currentEnergy >= cost;
        int chargeColor;

        if (isCharged) {
            chargeColor = Color.parseColor("#4CAF50"); // Green: Fully charged
        } else if (currentEnergy > 0) {
            chargeColor = Color.parseColor("#FF9800"); // Orange: Partially charged
        } else {
            chargeColor = Color.parseColor("#757575"); // Dark Gray: Zero charge
        }
        btn.setTextColor(Color.WHITE);

        // 3. Apply Visuals via LayerDrawable
        if (btn.getBackground() instanceof android.graphics.drawable.LayerDrawable) {
            android.graphics.drawable.LayerDrawable layerDrawable = (android.graphics.drawable.LayerDrawable) btn.getBackground();

            // Find the 'progress' layer defined in the XML
            android.graphics.drawable.Drawable progressDrawable = layerDrawable.findDrawableByLayerId(android.R.id.progress);

            if (progressDrawable != null) {
                // Set the level (scale width)
                progressDrawable.setLevel(level);

                // Set the color dynamically
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                    progressDrawable.setColorFilter(new android.graphics.BlendModeColorFilter(chargeColor, android.graphics.BlendMode.SRC_ATOP));
                } else {
                    progressDrawable.setColorFilter(chargeColor, android.graphics.PorterDuff.Mode.SRC_ATOP);
                }
            }
        }

        // 4. Apply Final State
        btn.setEnabled(isCharged);

        // Set text color to white for better contrast
        btn.setTextColor(isCharged ? Color.WHITE : Color.parseColor("#E0E0E0"));
    }
    private void handleAttackSelection(String type, String fixedClass) {
        if (currentState != BattleState.CHOOSE_ACTION) return;

        selectedAttackType = type;

        // --- Energy and HP Check ---
        try {
            JSONArray playerTeam = stateManager.getPlayerTeam();
            int activeIndex = stateManager.getPlayerActiveIndex();

            if (playerTeam.length() <= activeIndex) return;

            JSONObject activePokemon = playerTeam.getJSONObject(activeIndex);
            int currentEnergy = stateManager.getPlayerEnergy();
            int requiredEnergy = getRequiredEnergy(type);

            if (activePokemon.optInt("currentHP", 1) <= 0) {
                Toast.makeText(this, "Cannot attack! Your active Pokémon has fainted.", Toast.LENGTH_SHORT).show();
                return;
            }

            if (currentEnergy < requiredEnergy) {
                Toast.makeText(this, "Not enough Energy! Requires " + requiredEnergy + " Energy.", Toast.LENGTH_SHORT).show();
                return;
            }

        } catch (JSONException e) {
            Log.e("BattleActivity", "Error reading active Pokémon data or state.", e);
            return;
        }
        // --- End Check ---

        if (fixedClass != null) {
            selectedAttackClass = fixedClass;
            transitionToChooseTarget();
        } else {
            transitionToChooseClass();
        }
    }

    private int getRequiredEnergy(String type) {
        switch (type) {
            case "Standard": return 0;
            case "Power": return 2;
            case "AoE": return 3;
            default: return Integer.MAX_VALUE;
        }
    }

    private void handleClassSelection(String chosenClass) {
        if (currentState != BattleState.CHOOSE_CLASS) return;
        selectedAttackClass = chosenClass;
        transitionToChooseTarget();
    }


    // --- STATE TRANSITION METHODS (Simplified) ---

    /**
     * Checks if the player has any reserve Pokémon that can be switched into.
     * A viable target is a Pokémon that is not active and has currentHP > 0.
     * @return true if at least one switchable, non-fainted reserve Pokémon exists.
     */
    private boolean hasViableSwitchTarget() {
        try {
            JSONArray playerTeam = stateManager.getPlayerTeam();
            int activeIndex = stateManager.getPlayerActiveIndex();

            for (int i = 0; i < playerTeam.length(); i++) {
                if (i != activeIndex) {
                    JSONObject pokemon = playerTeam.getJSONObject(i);
                    // Check if currentHP is greater than 0
                    if (pokemon.optInt("currentHP", 0) > 0) {
                        // Found a non-active, non-fainted Pokémon
                        return true;
                    }
                }
            }
        } catch (JSONException e) {
            Log.e("BattleActivity", "Error checking viable switch target.", e);
        }
        return false;
    }

    private void transitionToChooseSwitch() {
        if(hasSwitchedThisTurn){
            Toast.makeText(this, "You have already switched this turn!", Toast.LENGTH_SHORT).show();
            return;
        }
        if (stateManager.getPlayerEnergy() < 1) {
            Toast.makeText(this, "Switching costs 1 Energy. Not enough Energy!", Toast.LENGTH_SHORT).show();
            return;
        }

        // --- NEW: Check for viable targets before switching state ---
        if (!hasViableSwitchTarget()) {
            Toast.makeText(this, "No non-fainted reserve Pokémon to switch into.", Toast.LENGTH_SHORT).show();
            // The UI will already hide the button, but this catches if the user force-clicks or state changes.
            return;
        }
        // --- END NEW CHECK ---

        currentState = BattleState.CHOOSE_SWITCH;
        updateUI();
    }

    private void transitionToChooseClass() {
        currentState = BattleState.CHOOSE_CLASS;
        updateUI();
    }

    private void transitionToChooseTarget() {
        currentState = BattleState.CHOOSE_TARGET;
        updateUI();
    }

    private void transitionToChooseAction() {
        if (currentState == BattleState.CHOOSE_ACTION) return;
        currentState = BattleState.CHOOSE_ACTION;
        updateUI();
        updateEnergyAttackButtons();
    }

    // --- UI Update Logic (Centralized Control) ---

    private void updateUI() {
        // --- Global Reset ---
        primaryAttackMenu.setVisibility(View.GONE);
        classSelectMenu.setVisibility(View.GONE);
        btnSwitchPokemon.setVisibility(View.GONE); // Default to gone
        updatePlayerCardClickability(false);
        setMenuButtonsEnabled(false); // Default disabled
        // --- End Global Reset ---

        switch (currentState) {
            case CHOOSE_ACTION:
                if (primaryAttackMenu != null) primaryAttackMenu.setVisibility(View.VISIBLE);

                if (btnSwitchPokemon != null) {
                    // --- NEW LOGIC: Check if there are any available switch targets ---
                    boolean hasTargets = hasViableSwitchTarget();
                    int requiredEnergy = 1;
                    boolean canAfford = stateManager.getPlayerEnergy() >= requiredEnergy;
                    boolean canSwitch = canAfford && !hasSwitchedThisTurn;
                    // --- END NEW LOGIC ---

                    if (hasTargets) {
                        // Only show the button if there is a Pokémon to switch to
                        btnSwitchPokemon.setVisibility(View.VISIBLE);
                        btnSwitchPokemon.setEnabled(canSwitch);
                        btnSwitchPokemon.setAlpha(canSwitch ? 1.0f : 0.5f); // Dim if disabled
                        btnSwitchPokemon.setBackgroundResource(R.drawable.btn_switch_gradient_ripple);
                        btnSwitchPokemon.setText("Switch (E-" + requiredEnergy + (hasSwitchedThisTurn ? " - USED)" : ")"));
                    } else {
                        // If no viable targets, hide the button completely
                        btnSwitchPokemon.setVisibility(View.GONE);
                    }
                }

                if (tvBattleLog != null) tvBattleLog.setText("You Turn! Choose an action.");
                setMenuButtonsEnabled(true);
                updateEnergyAttackButtons();
                break;

            case CHOOSE_CLASS:
                // Choosing attack class: Show Class Select Menu
                classSelectMenu.setVisibility(View.VISIBLE);
                if (tvBattleLog != null) tvBattleLog.setText("Choose " + selectedAttackType + " attack class: Physical or Special?");
                setMenuButtonsEnabled(true);
                break;

            case CHOOSE_TARGET:
                // Choosing attack target: Menus hidden, target clickable
                if (tvBattleLog != null) tvBattleLog.setText("🎯 Select an opponent to attack (Click the opponent's active card).");
                break;

            case CHOOSE_SWITCH:
                // Choosing Pokémon to switch: Menus hidden, Player Cards clickable
                if (tvBattleLog != null) tvBattleLog.setText("Select a reserve Pokémon to switch in (Costs 1 Energy).");
                updatePlayerCardClickability(true); // Player cards become active targets
                break;

            case WAIT_FOR_SERVER:
            default:
                // Wait state: Everything is hidden/disabled
                // Log message is handled by onBattleStateUpdate when playerTurn=false
                break;
        }
    }


    private void setMenuButtonsEnabled(boolean enabled) {
        if (primaryAttackMenu != null) {
            for (int i = 0; i < primaryAttackMenu.getChildCount(); i++) {
                primaryAttackMenu.getChildAt(i).setEnabled(enabled);
            }
        }
        if (btnClassPhysical != null) btnClassPhysical.setEnabled(enabled);
        if (btnClassSpecial != null) btnClassSpecial.setEnabled(enabled);
        // btnSwitchPokemon is handled separately in updateUI for visibility/enabling
        // if (btnSwitchPokemon != null) btnSwitchPokemon.setEnabled(enabled);
    }

    private void highlightTargetCard(boolean highlight) {
        // Omitted for brevity.
    }


    // --- TARGET SELECTION & SERVER EMISSION ---

    private void handleOpponentCardClick(int targetIndex) {
        if (currentState != BattleState.CHOOSE_TARGET) {
            Toast.makeText(this, "It's not time to choose a target yet! Choose an attack first.", Toast.LENGTH_SHORT).show();
            Log.w("Battle", "Opponent card clicked when state was: " + currentState.name());
            return;
        }

        JSONObject actionData = new JSONObject();
        try {
            actionData.put("actionType", "attack");
            actionData.put("type", selectedAttackType);
            actionData.put("class", selectedAttackClass);
            actionData.put("targetIndex", targetIndex);
        } catch (JSONException e) {
            Log.e("Battle", "Error creating action data.", e);
            return;
        }

        mSocket.emit("battleTurn", actionData);

        // --- Transition to Wait State ---
        currentState = BattleState.WAIT_FOR_SERVER;
        if (tvBattleLog != null) tvBattleLog.setText("⚔️ " + selectedAttackType + " (" + selectedAttackClass + ") attack launched! Waiting for result...");

        // Clean up UI and reset variables
        updateUI(); // Resets menus/buttons visibility and disabled state
        selectedAttackType = "";
        selectedAttackClass = "";
    }


    // --- Card View Setup & Update Logic (Unchanged) ---
    private BattlePokemonViewHolder createAndAssignCard(int placeholderId, ConstraintLayout parent) {
        View placeholder = findViewById(placeholderId);
        View actualCardView = LayoutInflater.from(this).inflate(R.layout.battle_pokemon_card, parent, false);
        ConstraintLayout.LayoutParams constraintLayout = (ConstraintLayout.LayoutParams) placeholder.getLayoutParams();
        ConstraintLayout.LayoutParams actualLayoutParams = new ConstraintLayout.LayoutParams(
                constraintLayout.width,
                constraintLayout.height
        );
        // Copy all constraints
        actualLayoutParams.setMargins(constraintLayout.leftMargin, constraintLayout.topMargin, constraintLayout.rightMargin, constraintLayout.bottomMargin);
        actualLayoutParams.topToTop = constraintLayout.topToTop;
        actualLayoutParams.bottomToBottom = constraintLayout.bottomToBottom;
        actualLayoutParams.startToStart = constraintLayout.startToStart;
        actualLayoutParams.endToEnd = constraintLayout.endToEnd;
        actualLayoutParams.topToBottom = constraintLayout.topToBottom;
        actualLayoutParams.bottomToTop = constraintLayout.bottomToTop;
        actualLayoutParams.startToEnd = constraintLayout.startToEnd;
        actualLayoutParams.endToStart = constraintLayout.endToStart;
        actualLayoutParams.horizontalBias = constraintLayout.horizontalBias;
        actualLayoutParams.verticalBias = constraintLayout.verticalBias;

        actualCardView.setLayoutParams(actualLayoutParams);
        parent.addView(actualCardView);
        placeholder.setVisibility(View.GONE);

        cardRootViewMap.put(placeholderId, actualCardView);
        return new BattlePokemonViewHolder(actualCardView);
    }

    private void setupCardViews() {
        // Opponent Listeners
        cardViewMap.put(OPPONENT_ACTIVE_ID, createAndAssignCard(OPPONENT_ACTIVE_ID, opponentTeamContainer));
        cardViewMap.put(OPPONENT_RESERVE1_ID, createAndAssignCard(OPPONENT_RESERVE1_ID, opponentTeamContainer));
        cardViewMap.put(OPPONENT_RESERVE2_ID, createAndAssignCard(OPPONENT_RESERVE2_ID, opponentTeamContainer));

        // Player Listeners
        cardViewMap.put(PLAYER_ACTIVE_ID, createAndAssignCard(PLAYER_ACTIVE_ID, myTeamContainer));
        cardViewMap.put(PLAYER_RESERVE1_ID, createAndAssignCard(PLAYER_RESERVE1_ID, myTeamContainer));
        cardViewMap.put(PLAYER_RESERVE2_ID, createAndAssignCard(PLAYER_RESERVE2_ID, myTeamContainer));

        for (BattlePokemonViewHolder holder : cardViewMap.values()) {
            holder.hide();
        }
    }

    private void updateBattleCards(JSONArray team, int activeIndex, boolean isPlayer, JSONObject state) throws JSONException {
        // ... (Update Card logic remains the same) ...
        int activeId, reserve1Id, reserve2Id;
        if (isPlayer) {

            activeId = PLAYER_ACTIVE_ID;
            reserve1Id = PLAYER_RESERVE1_ID;
            reserve2Id = PLAYER_RESERVE2_ID;
        } else {
            activeId = OPPONENT_ACTIVE_ID;
            reserve1Id = OPPONENT_RESERVE1_ID;
            reserve2Id = OPPONENT_RESERVE2_ID;
        }

        BattlePokemonViewHolder activeHolder = cardViewMap.get(activeId);
        View activeRootView = cardRootViewMap.get(activeId);
        BattlePokemonViewHolder reserve1Holder = cardViewMap.get(reserve1Id);
        BattlePokemonViewHolder reserve2Holder = cardViewMap.get(reserve2Id);

        // Active Card
        if (team.length() > activeIndex) {
            activeHolder.update(team.getJSONObject(activeIndex), true, state);
            if(isPlayer){
                activeRootView.setTag(POKEMON_INDEX_TAG_KEY, activeIndex);
            }
        } else {
            activeHolder.hide();
            if(isPlayer){
                activeRootView.setTag(POKEMON_INDEX_TAG_KEY, activeIndex);
            }
        }

        // Reserve cards
        int reserveCount = 0;
        BattlePokemonViewHolder[] reserveHolders = {reserve1Holder, reserve2Holder};
        int[] reserveIds = {reserve1Id, reserve2Id};

        for (int i = 0; i < team.length(); i++) {
            if (i != activeIndex) {
                if (reserveCount < 2) {
                    View reserveRootView = cardRootViewMap.get(reserveIds[reserveCount]);
                    reserveHolders[reserveCount].update(team.getJSONObject(i), false, state);

                    if(isPlayer){
                        reserveRootView.setTag(POKEMON_INDEX_TAG_KEY, i);
                    }

                    reserveCount++;
                }
            }
        }
        // Hide unused reserve slots
        while (reserveCount < 2) {
            if (reserveHolders[reserveCount] != null) {
                reserveHolders[reserveCount].hide();
                if(isPlayer){
                    View reserveRootView = cardRootViewMap.get(reserveIds[reserveCount]);
                    reserveRootView.setTag(POKEMON_INDEX_TAG_KEY, -1);
                }
            }
            reserveCount++;
        }
    }

    private void updatePlayerCardClickability(boolean clickable) {
        int[] playerCardIds = {PLAYER_ACTIVE_ID, PLAYER_RESERVE1_ID, PLAYER_RESERVE2_ID};

        for (int id : playerCardIds) {
            View cardView = cardRootViewMap.get(id);
            if (cardView != null) {
                if (clickable) {
                    cardView.setOnClickListener(v -> {
                        Integer clickedIndex = (Integer) v.getTag(POKEMON_INDEX_TAG_KEY);

                        if(clickedIndex != null & clickedIndex != -1){
                            handlePlayerCardClick(clickedIndex);
                        }else{
                            Toast.makeText(this, "Cannot switch to this slot.", Toast.LENGTH_SHORT).show();
                        }

                    });
                } else {
                    cardView.setOnClickListener(null);
                }
            }
        }
    }

    private void handlePlayerCardClick(int index) {
        if (currentState != BattleState.CHOOSE_SWITCH) return;

        // 1. Perform client-side checks (Server will re-check)
        if (index == stateManager.getPlayerActiveIndex()) {
            Toast.makeText(this, "That Pokémon is already active!", Toast.LENGTH_SHORT).show();
            return;
        }

        try {
            if (stateManager.getPlayerTeam().getJSONObject(index).optInt("currentHP", 0) <= 0) {
                Toast.makeText(this, "That Pokémon has fainted and cannot switch in!", Toast.LENGTH_SHORT).show();
                return;
            }
        } catch (JSONException e) {
            Log.e("BattleActivity", "Error checking fainted status for switch.", e);
            return;
        }

        // 2. Execute Switch Action
        JSONObject actionData = new JSONObject();
        try {
            actionData.put("actionType", "switch");
            actionData.put("newActiveIndex", index);
        } catch (JSONException e) {
            Log.e("Battle", "Error creating switch action data.", e);
            return;
        }

        mSocket.emit("battleTurn", actionData);

        // 3. Transition to Wait State
        hasSwitchedThisTurn = true;
        currentState = BattleState.WAIT_FOR_SERVER;
        if (tvBattleLog != null) tvBattleLog.setText("🔄 Switching Pokémon! Waiting for server confirmation...");
        updateUI(); // Set UI to wait state
    }


    // --- Socket Emitter Listeners (Finalized) ---

    private final Emitter.Listener onBattleStateUpdate = args -> {
        if (args.length > 0) {
            JSONObject state = (JSONObject) args[0];
            runOnUiThread(() -> {
                try {
                    boolean comingFromWait = (currentState == BattleState.WAIT_FOR_SERVER);

                    stateManager.updateState(state);

                    // Update header for multiplayer
                    boolean isMulti = state.optBoolean("isMultiplayer", false);
                    String opponentName = state.optString("opponentName", "Opponent");
                    tvBattleHeader.setText(prefs.getString(KEY_USERNAME, "Player") + " vs " + (isMulti ? opponentName : "CPU")); // Consolidated Header Fix

                    JSONArray playerTeam = stateManager.getPlayerTeam();
                    JSONArray opponentTeam = state.getJSONArray("opponentTeam");
                    int playerActiveIndex = stateManager.getPlayerActiveIndex();
                    int opponentActiveIndex = state.getInt("opponentActiveIndex");
                    String battleLog = state.getString("log");
                    int currentTurn = state.getInt("turn");

                    boolean playerTurn = state.optBoolean("playerTurn", false);

                    // --- Update Cards Dynamically ---
                    updateBattleCards(playerTeam, playerActiveIndex, true, state);
                    updateBattleCards(opponentTeam, opponentActiveIndex, false, state);

                    if (tvBattleLog != null) {
                        tvBattleLog.setText("Battle Log (Turn " + currentTurn + "): " + battleLog);
                    }

                    if (playerTurn) {
                        // ⭐ CRITICAL FIX 2: Reset hasSwitchedThisTurn if coming from wait OR it's the first turn.
                        if(comingFromWait || currentTurn == 1){
                            hasSwitchedThisTurn = false;
                        }
                        transitionToChooseAction();
                    } else {
                        currentState = BattleState.WAIT_FOR_SERVER;
                        // ⭐ FIX 3: Use the correct opponent name for the waiting message
                        String opponentLogName = state.optString("opponentName", "Opponent");
                        if (tvBattleLog != null) tvBattleLog.setText(opponentLogName + "'s Turn... Waiting for action.");
                        updateUI();
                    }


                } catch (Exception e) {
                    Log.e("BattleActivity", "Error processing battle state: " + e.getMessage());
                    Toast.makeText(BattleActivity.this, "Error updating UI.", Toast.LENGTH_SHORT).show();
                }
            });
        }
    };

    private final Emitter.Listener onBattleEnd = args -> {
        if (args.length > 0) {
            JSONObject result = (JSONObject) args[0];
            runOnUiThread(() -> {
                String winner = result.optString("winner", "Unknown");
                Toast.makeText(BattleActivity.this, "Battle Ended. Winner: " + winner, Toast.LENGTH_LONG).show();
                boolean playerWon = winner.equals("Player");

                if (tvBattleLog != null) {
                    tvBattleLog.setText("BATTLE ENDED: " + result.optString("summary", ""));
                }

                // ⭐ FIX 4: Delay transition to ResultActivity
                new android.os.Handler().postDelayed(() -> endBattle(playerWon), 2000);

            });
        }
    };


    private void endBattle(boolean playerWon){
        Intent intent = new Intent(BattleActivity.this, ResultActivity.class);

        intent.putExtra(ResultActivity.EXTRA_BATTLE_OUTCOME, playerWon);
        startActivity(intent);
        finish();
    }
    @Override
    protected void onDestroy() {
        super.onDestroy();
        mSocket.off("battleStateUpdate", onBattleStateUpdate);
        mSocket.off("battleEnd", onBattleEnd);
        mSocket.off("matchmakingUpdate", onMatchmakingUpdate); // Added this listener removal
    }
}