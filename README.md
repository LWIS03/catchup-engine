# CatchUp: an alpha-beta game engine

A Java engine that plays the board game **Catch-Up**, with a retro JavaFX interface. Play against the AI, watch it play itself, or connect two computers over a local network.

Built for the *Intelligent Search & Games* course (Maastricht University, 2026).

<p align="center">
  <img src="docs/game.png" alt="A game in progress on the hexagonal board" width="380">
  <img src="docs/setup.png" alt="Setup screen: human or AI for each colour, and thinking time" width="380">
</p>

## The game

Catch-Up is played on a hexagonal board with 61 cells, five per side. White and Black take turns filling empty cells, and stones never move.

- White opens with **1 stone**. After that, each turn is **1 or 2 stones**.
- **The catch-up rule:** if a player's turn makes their largest group bigger than it was, and at least as big as the opponent's, the opponent may place **up to 3 stones** on the next turn.
- The game ends when the board is full. The **largest connected group** wins. If those are equal, the second-largest groups are compared, and so on.

Growing your group helps the opponent, so timing matters as much as size.

### Why it is hard for a computer

A move is a *set* of stones, so the number of moves explodes. With 42 empty cells there are 903 possible moves in a normal turn, and with 41 there are 11,521 in a bonus turn. Searching even a few turns ahead depends on pruning well.

## How the engine works

The core is a minimax search with alpha-beta pruning, in [`CatchUpAI.java`](source/src/main/java/um/catchup/catchup/backend/board/CatchUpAI.java).

| Technique | What it does here |
|---|---|
| **Iterative deepening** | Searches depth 1, 2, 3… until time runs out, trying the previous best move first |
| **Principal variation search** | Searches the first move fully and the rest with a null window, repeating only those that turn out better |
| **Transposition table** | About 1 million entries, indexed by a Zobrist hash of the stones, side to move and bonus |
| **Move ordering** | Transposition-table move, two killer moves, refutation move, then history heuristic |
| **Frontier evaluation** | One turn before the depth limit, computes the largest group the player can reach without generating every move |
| **Incremental groups** | Playing a move only explores groups touching the new stones; undo restores saved values |
| **Time control** | Divides the remaining time over the expected turns, keeping a safety reserve |

**Evaluation.** A position scores `1000 × (own largest group − opponent's largest group)` plus a positional term limited to ±999. The positional term rewards free cells around the largest group and stones near the centre, so it only decides between positions with the same group difference.

## Results

### Move ordering

Average number of moves searched before a cutoff (depth 3, 8 positions; lower is better):

| Version | Moves per cutoff |
|---|---:|
| No ordering | 31.8 |
| + history heuristic | 2.80 |
| + refutation table | 2.14 |
| + killer moves | 1.77 |
| **+ transposition-table move and PVS (final)** | **1.72** |

In the final engine, 86% of cutoffs come from the first move tried, up from 19% without ordering.

### Playing strength

Each variant played 40 games against the final engine: 20 random openings, both colours, 30 seconds per side.

| Variant | Won–lost | p |
|---|---:|---:|
| Group size only, no positional terms | 2–38 | < 0.001 |
| Plain alpha-beta, no enhancements | 9–31 | < 0.001 |
| No search enhancements (history kept) | 10–30 | 0.002 |
| No positional knowledge in the leaves | 10–30 | 0.002 |
| Adjacency filter on | 16–24 | 0.27 |
| No frontier evaluation | 17–23 | 0.43 |
| No killer moves | 17–23 | 0.43 |
| No transposition table | 18–22 | 0.64 |
| No PVS | 18–22 | 0.64 |
| No tie-break at the root | 19–21 | 0.87 |

Positional knowledge and the search enhancements *as a group* clearly matter. With 40 games, the effect of removing any single search technique is too small to separate from chance.

In a full game with 10 minutes per side, the engine completed depths 3 to 5 for most of the game and proved a win with 14 cells still empty.

### What did not work

- **Only considering cells next to a stone:** 3.3× faster, but it lost 16–24, so it is switched off.
- **A territory term in the evaluation:** won 163–77 at 10 seconds per side, but lost 8–12 at 120 seconds.
- **Never giving the opponent the bonus:** lost 22–38.
- **Weights fitted by logistic regression:** predicted winners better, but lost 15–25 to the hand-picked weights.

## Run it

You need **Windows** and **Java 23 or newer**. JavaFX is included in the jar.

Download the repository and double-click [`executable/run.bat`](executable/run.bat), or run:

```
cd executable
java -jar CatchUp.jar
```

The "Unsupported JavaFX configuration" warning is harmless. The terminal shows the AI's search statistics as it thinks.

**Playing:** choose Human or AI for each colour and the AI's total time, then press *Play*. Click cells to place stones, click again to remove them, and press *End turn*.

**Playing over a network:** press *Network game...* on both computers. One hosts and plays White; the other enters the address shown and plays Black. Either side can be a human or the AI. It uses TCP port 5000.

## Build from source

You need JDK 23. The included Maven wrapper downloads everything else:

```
cd source
mvnw javafx:run
```

On macOS or Linux, use `./mvnw javafx:run`. I have only run the project on Windows.

### Benchmarks

After `mvnw compile`, from the `source` folder:

```
java -cp target/classes um.catchup.catchup.backend.board.AIBench zobrist
java -cp target/classes um.catchup.catchup.backend.board.AIBench tt
java -cp target/classes um.catchup.catchup.backend.board.AIBench match filter 20 2
```

These check the hashing, compare the search with and without the transposition table, and play 20 games at depth 2 with and without the adjacency filter. `kill` and `pvs` work like `tt`.

The reference values stored in `AIBench` predate the current evaluation scale, so the full benchmark marks those rows as `DISTINTO` (different).

## Project structure

```
executable/                 Runnable jar and Windows launcher
source/                     Maven project
  src/main/java/um/catchup/catchup/
    *.java                  JavaFX interface
    backend/board/
      CatchUpAI.java          Search, evaluation and time control
      TranspositionTable.java Transposition table
      Game.java               Rules, turns and undo
      BoardGame.java          Board, groups and Zobrist hashing
      AIBench.java            Benchmarks and engine matches
      NetworkPeer.java        Network protocol
      RemoteAI.java           Remote opponent, used like a local engine
      NetMatch.java           AI-vs-AI network games from the terminal
  src/main/resources/       Screen layouts and styles
```

Some code comments are in Spanish.

## Use of generative AI

I wrote the engine code myself. Generative AI helped me plan the work, explained techniques such as transposition tables, killer moves and PVS, and tested and reviewed my code. It was also used for the JavaFX interface, the test harness and the programs that ran the experiments.

## Author

Lluis Itarte Sahun
