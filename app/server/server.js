const express = require("express");
const http = require("http");
const { Server } = require("socket.io");
const axios = require("axios");

const app = express();
const server = http.createServer(app);
const io = new Server(server, {
  cors: {
    origin: "*",
  },
});

const PORT = 3000;

let waitingPlayers = []; // store connected players
const activeBattles = new Map(); // Store active battle states by socket.id
const socketToBattleMap = new Map();

/**
 * Fetches one random Pokémon including its image URL.
 * @returns {Promise<object>} Pokémon data object.
 */
async function getRandomPokemon() {
  const randomId = Math.floor(Math.random() * 151) + 1; // 1-151
  const response = await axios.get(
    `https://pokeapi.co/api/v2/pokemon/${randomId}`
  );
  return {
    id: randomId,
    name: response.data.name,
    imageUrl: response.data.sprites.other["official-artwork"].front_default,
    stats: response.data.stats.map((stat) => ({
      name: stat.stat.name,
      base: stat.base_stat,
    })),
    types: response.data.types.map((t) => t.type.name),
  };
}

/**
 * Fetches 10 random Pokémon for the selection screen.
 * @returns {Promise<Array<object>>} List of 10 Pokémon.
 */
async function getTenRandomPokemon() {
  const pokemonList = [];
  for (let i = 0; i < 10; i++) {
    const pokemon = await getRandomPokemon();
    pokemonList.push(pokemon);
  }
  return pokemonList;
}

/**
 * Fetches 3 random Pokémon for the opponent's team.
 * @returns {Promise<Array<object>>} List of 3 Pokémon.
 */
async function getThreeRandomPokemon() {
  const pokemonList = [];
  for (let i = 0; i < 3; i++) {
    const pokemon = await getRandomPokemon();
    pokemonList.push(pokemon);
  }
  return pokemonList;
}

/**
 * Calculates a simplified total power level for a Pokémon.
 * @param {object} pokemon
 * @returns {number} The total power score.
 */
function calculatePower(pokemon) {
  // Sum of important base stats
  const stats = pokemon.stats;
  let power = 0;
  for (const s of stats) {
    if (
      [
        "attack",
        "defense",
        "speed",
        "special-attack",
        "special-defense",
        "hp",
      ].includes(s.name)
    ) {
      power += s.base;
    }
  }
  return power;
}

/**
 * Gets the energy cost and damage multiplier for a given attack type.
 * @param {string} type - The attack type (Standard, Power, AoE).
 * @returns {object} { cost, multiplier }
 */
function getAttackDetails(type) {
  switch (type) {
    case "Standard":
      return { cost: 0, multiplier: 1.0 };
    case "Power":
      return { cost: 2, multiplier: 2.0 };
    case "AoE":
      return { cost: 3, multiplier: 1.0 };
    default:
      return { cost: 0, multiplier: 1.0 };
  }
}

/**
 * Simulates a single attack damage calculation.
 * @param {object} attacker - The attacking Pokémon state.
 * @param {object} defender - The defending Pokémon state.
 * @param {string} attackClass - "Physical" or "Special".
 * @param {number} damageMultiplier - The multiplier (1.0, 2.0, etc.).
 * @returns {number} The calculated damage.
 */
function calculateDamage(attacker, defender, attackClass, damageMultiplier) {
  // Get the base stats for ATK/DEF based on the class
  const attackerStat = attacker.stats.find(
    (s) => s.name === (attackClass === "Physical" ? "attack" : "special-attack")
  ).base;
  const defenderStat = defender.stats.find(
    (s) =>
      s.name === (attackClass === "Physical" ? "defense" : "special-defense")
  ).base; // Damage formula (Base Power + Attacker Stat - Defender Stat) * Multiplier

  const baseDamage = 20;
  let damage = Math.max(
    1, // Damage is always at least 1
    Math.floor(
      (baseDamage + attackerStat / 10 - defenderStat / 15) * damageMultiplier
    )
  );
  return damage;
}

/**
 * Find the first available (non-fainted) Pokemon and switches it to active slot
 * @param {object} battleState - The current battle state object
 * @param {number} playerIndex - 0 for P1, 1 for P2
 * @returns {boolean} True if a switch was successful, false if the entire team fainted
 */
function forcePlayerSwitch(battleState, playerIndex) {
  const teamKey = playerIndex === 0 ? "player1Team" : "player2Team";
  const activeIndexKey =
    playerIndex === 0 ? "player1ActiveIndex" : "player2ActiveIndex";
  const playerTeam = battleState[teamKey];

  for (let i = 0; i < playerTeam.length; i++) {
    if (playerTeam[i].currentHP > 0) {
      battleState[activeIndexKey] = i;
      return true;
    }
  }
  return false; // Entire team fainted
}

/**
 * Executes a voluntary switch of the active pokemon
 * @param {object} battleState - The current battle state object.
 * @param {number} playerIndex - 0 for P1, 1 for P2
 * @param {number} newActiveIndex - The index of the Pokémon to switch in.
 * @returns {boolean} True if the switch was successful and the Pokémon is valid.
 */
function handleSwitch(battleState, playerIndex, newActiveIndex) {
  const teamKey = playerIndex === 0 ? "player1Team" : "player2Team";
  const activeIndexKey =
    playerIndex === 0 ? "player1ActiveIndex" : "player2ActiveIndex";
  const playerTeam = battleState[teamKey];

  if (newActiveIndex < 0 || newActiveIndex >= playerTeam.length) {
    return false; // invalid index
  }
  if (newActiveIndex === battleState[activeIndexKey]) {
    return false;
  }
  if (playerTeam[newActiveIndex].currentHP <= 0) {
    return false;
  }

  battleState[activeIndexKey] = newActiveIndex;
  return true; // Switch successful
}

/**
 * Simulates a single attack turn.
 * @param {object} battleState - The current battle state.
 * @param {number} attackerIndex - 0 for P1, 1 for P2.
 * @param {object} action - The action taken (e.g., {type: "Standard", class: "Physical", targetIndex: 0}).
 * @returns {object} The result of the turn.
 */
async function simulateAttack(battleState, attackerIndex, action) {
  // Determine keys for attacker and defender based on attackerIndex
  const attackerTeamKey = attackerIndex === 0 ? "player1Team" : "player2Team";
  const attackerActiveIndexKey =
    attackerIndex === 0 ? "player1ActiveIndex" : "player2ActiveIndex";
  const attackerEnergyKey =
    attackerIndex === 0 ? "player1Energy" : "player2Energy";

  const defenderTeamKey = attackerIndex === 0 ? "player2Team" : "player1Team";
  const defenderActiveIndexKey =
    attackerIndex === 0 ? "player2ActiveIndex" : "player1ActiveIndex";

  let attackerPoke =
    battleState[attackerTeamKey][battleState[attackerActiveIndexKey]];
  let defenderPoke =
    battleState[defenderTeamKey][battleState[defenderActiveIndexKey]];

  const { cost, multiplier } = getAttackDetails(action.type);
  let logMessages = [];

  // 1. Energy Check (Should already be done client-side, but server re-checks)
  if (battleState[attackerEnergyKey] < cost) {
    return {
      log: `Error: ${attackerPoke.name} tried to attack, but not enough energy!`,
      endBattle: false,
    };
  }

  // 2. Apply Energy and Gain
  const energyGained = 1;
  battleState[attackerEnergyKey] = Math.min(
    5,
    battleState[attackerEnergyKey] - cost + energyGained
  );

  // 3. Determine Targets
  let targets = [];
  if (action.type === "AoE") {
    targets = battleState[defenderTeamKey].filter((p) => p.currentHP > 0);
  } else {
    // For single target attacks (Standard, Power)
    const targetIndex = action.targetIndex;
    const targetPoke = battleState[defenderTeamKey][targetIndex];
    // Ensure the target is valid and not fainted (only check if targetIndex is provided)
    if (
      targetIndex !== undefined &&
      (targetIndex < 0 ||
        targetIndex >= battleState[defenderTeamKey].length ||
        targetPoke.currentHP <= 0)
    ) {
      // Fallback to active defender if an invalid target was specified
      const activeDefenderIndex = battleState[defenderActiveIndexKey];
      const activeDefender = battleState[defenderTeamKey][activeDefenderIndex];
      if (activeDefender && activeDefender.currentHP > 0) {
        targets.push(activeDefender);
        logMessages.push(
          `Note: Invalid target index provided. Targeting active Pokémon ${activeDefender.name}.`
        );
      } else {
        return {
          log: `Error: ${attackerPoke.name} attacked an invalid or fainted target!`,
          endBattle: false,
        };
      }
    } else if (targetIndex !== undefined) {
      targets.push(targetPoke);
    } else {
      // Default to active defender if no targetIndex is given (client-side error prevention)
      targets.push(defenderPoke);
    }
  }

  logMessages.push(
    `${attackerPoke.name} uses ${action.type} (${action.class})!`
  );

  let isDefenderFainted = false;

  // 4. Apply Damage
  for (const targetPoke of targets) {
    const damage = calculateDamage(
      attackerPoke,
      targetPoke,
      action.class,
      multiplier
    );

    targetPoke.currentHP = Math.max(0, targetPoke.currentHP - damage);
    logMessages.push(
      `Hit ${targetPoke.name} for -${damage} damage. (${targetPoke.currentHP} HP left)`
    );

    if (targetPoke.currentHP <= 0) {
      logMessages.push(`${targetPoke.name} fainted!`);
      isDefenderFainted = true;
    }
  }

  // 5. Defender Faint Check (if active target fainted, force switch)
  const opponentIndex = attackerIndex === 0 ? 1 : 0;
  if (isDefenderFainted && defenderPoke.currentHP <= 0) {
    const switchSuccess = forcePlayerSwitch(battleState, opponentIndex);
    if (!switchSuccess) {
      // Game Over for defender
      const winnerKey = attackerIndex === 0 ? "player1" : "player2";
      return {
        log: logMessages.join(" "),
        endBattle: true,
        winner: battleState[`${winnerKey}Id`],
        summary: `${
          battleState[`${opponentIndex === 0 ? "player1" : "player2"}Name`]
        } team fainted!`,
      };
    }

    defenderPoke =
      battleState[defenderTeamKey][battleState[defenderActiveIndexKey]];
    logMessages.push(
      `Automatic switch! ${defenderPoke.name} is now active for P${
        opponentIndex + 1
      }.`
    );
  }

  return { log: logMessages.join(" "), endBattle: false };
}

// =========================================================
// ⭐ MULTIPLAYER CORE LOGIC
// =========================================================

/**
 * Create a new battle state object.
 * @param {object} player1 - Player 1 object { id, team, username }
 * @param {object} player2 - Player 2 object { id, team, username }
 * @returns {object} The initial battle state.
 */
function createPvpBattleState(player1, player2) {
  const createBattlePokemon = (p) => ({
    ...p,
    maxHP: calculatePower(p),
    currentHP: calculatePower(p),
  });

  // Randomly decide which player goes first
  const player1Starts = Math.random() < 0.5;

  return {
    battleId: player1.id + player2.id,
    player1Id: player1.id,
    player2Id: player2.id,
    player1Name: player1.username,
    player2Name: player2.username,
    player1Team: player1.team.map(createBattlePokemon),
    player2Team: player2.team.map(createBattlePokemon),
    player1ActiveIndex: 0,
    player2ActiveIndex: 0,
    turn: 1,
    player1Energy: 0,
    player2Energy: 0,
    isMultiplayer: true,
    // The player who goes first has their turn set to true
    player1Turn: player1Starts,
    player2Turn: !player1Starts,
    log:
      "Battle started! " +
      (player1Starts
        ? `${player1.username}'s turn!`
        : `${player2.username}'s turn!`),
  };
}

/**
 * Sends a battle state update to both players in a battle.
 * The state is customized to ensure each player sees their team as 'playerTeam'
 * and the opponent's team as 'opponentTeam'.
 * @param {object} battleState - The common battle state.
 */
function emitBattleStateUpdate(battleState) {
  const socket1 = io.sockets.sockets.get(battleState.player1Id);
  const socket2 = io.sockets.sockets.get(battleState.player2Id);

  // Function to create a client-specific state
  const getClientState = (isPlayer1) => {
    const activePlayerKey = isPlayer1 ? "player1" : "player2";
    const opponentPlayerKey = isPlayer1 ? "player2" : "player1";

    // Base data common to both
    let clientState = {
      turn: battleState.turn,
      log: battleState.log,
      isMultiplayer: battleState.isMultiplayer,
      opponentName: battleState[`${opponentPlayerKey}Name`],

      // Your team (active player)
      playerTeam: battleState[`${activePlayerKey}Team`],
      playerActiveIndex: battleState[`${activePlayerKey}ActiveIndex`],
      playerEnergy: battleState[`${activePlayerKey}Energy`],
      playerTurn: battleState[`${activePlayerKey}Turn`],

      // Opponent's team (non-active player)
      opponentTeam: battleState[`${opponentPlayerKey}Team`],
      opponentActiveIndex: battleState[`${opponentPlayerKey}ActiveIndex`],
      opponentEnergy: battleState[`${opponentPlayerKey}Energy`], // Opponent's energy can be shown
    };

    return clientState;
  };

  if (socket1) {
    socket1.emit("battleStateUpdate", getClientState(true));
  }
  if (socket2 && battleState.player2Id !== "CPU") {
    // Don't try to send to "CPU"
    socket2.emit("battleStateUpdate", getClientState(false));
  }
}

/**
 * Emits a battle end message and cleans up the battle state.
 * @param {string} battleId - The ID of the battle to end.
 * @param {string} winnerId - The socket.id of the winner.
 * @param {string} summary - A summary message.
 */
function endPvpBattle(battleState, winnerId, summary) {
  const battleId = battleState.battleId;
  const socket1 = io.sockets.sockets.get(battleState.player1Id);
  const socket2 = io.sockets.sockets.get(battleState.player2Id);

  // Determine winner/loser client-side status
  const isPlayer1Winner = battleState.player1Id === winnerId;

  if (socket1) {
    socket1.emit("battleEnd", {
      winner: isPlayer1Winner ? "Player" : "Opponent",
      summary: summary,
    });
    socketToBattleMap.delete(battleState.player1Id);
  }
  if (socket2 && battleState.player2Id !== "CPU") {
    socket2.emit("battleEnd", {
      winner: !isPlayer1Winner ? "Player" : "Opponent",
      summary: summary,
    });
    socketToBattleMap.delete(battleState.player2Id);
  }

  activeBattles.delete(battleId);
  console.log(`Battle ${battleId} ended. Winner ID: ${winnerId}`);
}

/**
 * Logic to check the matchmaking queue and start a PvP battle if two players are waiting.
 * @param {object} player - The player who just joined the queue.
 */
function findOpponentAndStartBattle(player) {
  // Player object: { id: socket.id, team: playerTeam, username: string }

  if (waitingPlayers.length >= 1) {
    // Match found! Pop the first player from the queue
    const opponent = waitingPlayers.shift();

    console.log(`Match found: ${player.username} vs ${opponent.username}`);

    // Determine player 1 and player 2 to ensure consistent order in battle state
    // Player 1 is the one whose ID is lexicographically smaller
    const player1 = player.id < opponent.id ? player : opponent;
    const player2 = player.id < opponent.id ? opponent : player;

    // 1. Create Battle State
    const battleState = createPvpBattleState(player1, player2);
    const battleId = battleState.battleId;

    // 2. Store Battle State and Map Sockets to Battle
    activeBattles.set(battleId, battleState);
    socketToBattleMap.set(player1.id, battleId);
    socketToBattleMap.set(player2.id, battleId);

    // 3. Inform both clients
    emitBattleStateUpdate(battleState);
  } else {
    // No opponent yet, add to queue
    waitingPlayers.push(player);
    io.to(player.id).emit("matchmakingUpdate", {
      log: "Waiting for an opponent...",
    });
    console.log(
      `Player ${player.username} added to queue. Queue size: ${waitingPlayers.length}`
    );
  }
}

// =========================================================
// CPU LOGIC FOR SINGLE PLAYER
// =========================================================

/**
 * Executes a simple random move for the CPU (player 2)
 * @param {object} battleState
 */
async function handleCpuTurn(battleState) {
  // Check if the battle is actually single player mode
  if (battleState.player2Id !== "CPU") return;

  const cpuActiveIndexKey = "player2ActiveIndex";
  const cpuTeamKey = "player2Team";
  const playerActiveIndexKey = "player1ActiveIndex";

  const cpuPoke = battleState[cpuTeamKey][battleState[cpuActiveIndexKey]];

  if (cpuPoke.currentHP <= 0) {
    // Try to force switch the CPU's fainted Pokémon
    const switchSuccess = forcePlayerSwitch(battleState, 1);
    if (switchSuccess) {
      battleState.log += ` | CPU auto-switch to ${
        battleState[cpuTeamKey][battleState[cpuActiveIndexKey]].name
      }.`;
      return; // CPU is now ready to attack on its next turn
    } else {
      // CPU's entire team fainted: Game Over!
      return {
        endBattle: true,
        winner: battleState.player1Id, // Player 1 wins
        summary: `CPU's entire team fainted!`,
      };
    }
  }

  // Simple CPU attack logic
  const cpuAction = {
    actionType: "attack",
    type: "Standard",
    class: "Physical",
    targetIndex: battleState[playerActiveIndexKey],
  };

  // CPU is P2 (index 1)
  const cpuAttackResult = await simulateAttack(battleState, 1, cpuAction);

  battleState.log += ` | CPU Turn: ${cpuAttackResult.log}`;

  return cpuAttackResult;
}

// =========================================================
// SOCKET LOGIC
// =========================================================

io.on("connection", async (socket) => {
  console.log(`Player connected: ${socket.id}`);

  // Send the initial list of Pokémon for team selection
  const pokemons = await getTenRandomPokemon();
  socket.emit("pokemonList", pokemons);

  /**
   * Listener for starting a battle. Handles both single-player and multiplayer.
   * @param {object} data - { playerTeam: Array<Pokemon>, mode: 'single' | 'multi', username: string }
   */
  socket.on("startBattle", async (data) => {
    const { playerTeam, mode, username } = data;

    if (!playerTeam || playerTeam.length !== 3) {
      socket.emit("battleEnd", {
        winner: "Server",
        summary: "Invalid team size.",
      });
      return;
    }

    // ⭐ CONSOLE PRINT IMPLEMENTATION (Requested by user)
    console.log(`User with username: ${username} has chosen ${mode} mode.`);

    // Clean up any existing state for this socket before starting a new one
    activeBattles.delete(socketToBattleMap.get(socket.id));
    socketToBattleMap.delete(socket.id);
    waitingPlayers = waitingPlayers.filter((p) => p.id !== socket.id); // Remove from queue just in case

    if (mode === "single") {
      // --- SINGLE-PLAYER LOGIC ---
      const opponentTeam = await getThreeRandomPokemon();

      const createBattlePokemon = (p) => ({
        ...p,
        maxHP: calculatePower(p),
        currentHP: calculatePower(p),
      });

      const battleId = `single-${socket.id}-${Date.now()}`;

      const battleState = {
        battleId: battleId, // Unique ID
        player1Id: socket.id, // Only Player 1 is real
        player2Id: "CPU",
        player1Name: username,
        player2Name: "CPU",
        player1Team: playerTeam.map(createBattlePokemon),
        player2Team: opponentTeam.map(createBattlePokemon),
        player1ActiveIndex: 0,
        player2ActiveIndex: 0,
        turn: 1,
        player1Energy: 0,
        player2Energy: 0,
        isMultiplayer: false, // Flag for the client
        player1Turn: true, // Player always starts in single mode
        player2Turn: false,
        log: "Battle started! Choose your first move.",
      };

      activeBattles.set(battleId, battleState);
      socketToBattleMap.set(socket.id, battleId);

      // Emit the client-specific state (using the centralized function)
      emitBattleStateUpdate(battleState);
    } else if (mode === "multi") {
      // --- MULTI-PLAYER LOGIC: Join Queue ---
      const player = { id: socket.id, team: playerTeam, username };
      findOpponentAndStartBattle(player);
    }
  });

  /**
   * Centralized listener for a turn action (attack or switch).
   * @param {object} action - { actionType: "attack" | "switch", ... }
   */
  socket.on("battleTurn", async (action) => {
    const battleId = socketToBattleMap.get(socket.id);
    const battleState = activeBattles.get(battleId);

    if (!battleState) return;

    // 1. Determine the acting player (P1 or P2)
    let playerIndex;
    if (socket.id === battleState.player1Id) {
      playerIndex = 0; // Player 1 (P1)
    } else if (
      socket.id === battleState.player2Id &&
      battleState.isMultiplayer
    ) {
      playerIndex = 1; // Player 2 (P2) only if multiplayer
    } else {
      console.error(
        `Socket ${socket.id} not found in battle ${battleId} or is CPU in single mode`
      );
      return;
    }

    // Determine the keys for the acting player and opponent
    const activePlayerKey = playerIndex === 0 ? "player1" : "player2";
    const opponentPlayerKey = playerIndex === 0 ? "player2" : "player1";

    // 2. Turn Check
    if (!battleState[`${activePlayerKey}Turn`]) {
      battleState.log = `Error: It is not your turn, ${
        battleState[`${activePlayerKey}Name`]
      }!`;
      emitBattleStateUpdate(battleState);
      return;
    }

    // 3. Handle Action (Switch or Attack)
    let logMessages = [];
    let endBattleResult = null;

    const playerEnergyKey = `${activePlayerKey}Energy`;
    const playerActiveIndexKey = `${activePlayerKey}ActiveIndex`;
    const playerTeamKey = `${activePlayerKey}Team`;
    let playerPoke =
      battleState[playerTeamKey][battleState[playerActiveIndexKey]];

    if (action.actionType === "switch") {
      // --- HANDLE SWITCH ACTION ---
      const energyCost = 1;
      if (battleState[playerEnergyKey] < energyCost) {
        battleState.log = "Error: Not enough energy to switch!";
        emitBattleStateUpdate(battleState);
        return;
      }

      const switchSuccess = handleSwitch(
        battleState,
        playerIndex,
        action.newActiveIndex
      );

      if (switchSuccess) {
        battleState[playerEnergyKey] = Math.max(
          0,
          battleState[playerEnergyKey] - energyCost
        );
        playerPoke =
          battleState[playerTeamKey][battleState[playerActiveIndexKey]];
        logMessages.push(
          `${battleState[`${activePlayerKey}Name`]} switched to ${
            playerPoke.name
          }! Energy: -${energyCost}.`
        );
      } else {
        battleState.log = "Invalid switch target (already active or fainted)!";
        emitBattleStateUpdate(battleState);
        return;
      }
    } else if (action.actionType === "attack") {
      // --- HANDLE ATTACK ACTION ---
      const { cost } = getAttackDetails(action.type);

      if (battleState[playerEnergyKey] < cost) {
        battleState.log = "Error: Not enough energy for this attack!";
        emitBattleStateUpdate(battleState);
        return;
      }

      // Perform the attack and get the result (which also updates battleState in place)
      const attackResult = await simulateAttack(
        battleState,
        playerIndex,
        action
      );
      logMessages.push(attackResult.log);

      if (attackResult.endBattle) {
        endBattleResult = attackResult;
      }
    } else {
      // Invalid action type
      battleState.log = "Unknown action received!";
      emitBattleStateUpdate(battleState);
      return;
    }

    // 4. Post-Action Processing: Check Faints (for the attacker)
    playerPoke = battleState[playerTeamKey][battleState[playerActiveIndexKey]];
    if (playerPoke.currentHP <= 0) {
      logMessages.push(`${playerPoke.name} fainted!`);
      const pSwitchSuccess = forcePlayerSwitch(battleState, playerIndex);
      if (pSwitchSuccess) {
        playerPoke =
          battleState[playerTeamKey][battleState[playerActiveIndexKey]];
        logMessages.push(`Automatic switch! ${playerPoke.name} is now active.`);
      } else {
        // Attacker's entire team fainted: Game Over!
        endBattleResult = {
          endBattle: true,
          winner: battleState[`${opponentPlayerKey}Id`], // Opponent wins
          summary: `${
            battleState[`${activePlayerKey}Name`]
          }'s entire team fainted!`,
        };
      }
    }

    // 5. Check Game Over Condition (from attack or force switch)
    if (endBattleResult && endBattleResult.endBattle) {
      endPvpBattle(
        battleState,
        endBattleResult.winner,
        endBattleResult.summary
      );
      return;
    }

    // 6. Finalize Turn Switch for the *Current* Player
    battleState.log = logMessages.join(" | ");
    battleState.turn++;

    // Swap the turn flag
    battleState[`${activePlayerKey}Turn`] = false;

    // --- SINGLE-PLAYER CPU TURN EXECUTION ---
    if (!battleState.isMultiplayer) {
      const cpuResult = await handleCpuTurn(battleState);

      if (cpuResult && cpuResult.endBattle) {
        endPvpBattle(battleState, cpuResult.winner, cpuResult.summary);
        return;
      }

      // After P1 and CPU moves, it's P1's turn again in single mode
      battleState.player1Turn = true;
      battleState.player2Turn = false; // CPU is not on the next turn
      battleState.log += ` | Player1's Turn!`;
    } else {
      // --- MULTIPLAYER TURN SWITCH ---
      battleState[`${opponentPlayerKey}Turn`] = true;
      battleState.log += ` | ${
        battleState[`${opponentPlayerKey}Name`]
      }'s Turn!`;
    }

    // 7. Emit the updated state to all clients
    emitBattleStateUpdate(battleState);
  });

  socket.on("disconnect", () => {
    console.log(`Player disconnected: ${socket.id}`);

    // 1. Remove from waiting queue
    waitingPlayers = waitingPlayers.filter((p) => p.id !== socket.id);

    // 2. Check for active battle and end it (opponent wins)
    const battleId = socketToBattleMap.get(socket.id);
    const battleState = activeBattles.get(battleId);

    if (battleState) {
      const opponentId =
        socket.id === battleState.player1Id
          ? battleState.player2Id
          : battleState.player1Id;
      const opponentName =
        socket.id === battleState.player1Id
          ? battleState.player2Name
          : battleState.player1Name;

      // If the opponent is not the CPU, end the battle
      if (opponentId !== "CPU") {
        endPvpBattle(
          battleState,
          opponentId,
          `${opponentName} wins! Your opponent disconnected.`
        );
      } else {
        // In single-player, just clean up the state
        activeBattles.delete(battleId);
        socketToBattleMap.delete(socket.id);
      }
    }
  });
});

server.listen(PORT, () => {
  console.log(`Server running on http://localhost:${PORT}`);
});
