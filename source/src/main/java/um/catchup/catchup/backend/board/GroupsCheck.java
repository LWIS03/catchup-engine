package um.catchup.catchup.backend.board;

import java.lang.reflect.Field;
import java.util.*;

/**
 * Harness de comprobacion para {@link BoardGame#calculateGroups()}.
 *
 * NO modifica BoardGame. Usa reflexion para:
 *   - escribir colores en el mapa privado {@code Board}
 *   - leer las colas privadas {@code whiteTeam} / {@code blackTeam}
 *
 * Cada escenario define un resultado esperado (multiconjunto de tamanos de grupo)
 * y se compara con lo que produce calculateGroups(). Imhprime PASS / FAIL y, si
 * salta una excepcion, la muestra (eso tambien cuenta como fallo).
 *
 * Ejecutar:  java um.catchup.catchup.backend.board.GroupsCheck
 */
public class GroupsCheck {

    private static int passed = 0;
    private static int failed = 0;

    public static void main(String[] args) {
        // 1. Tablero vacio -> sin grupos en ningun equipo.
        run("Tablero vacio",
                Map.of(),
                List.of(), List.of());

        // 2. Una sola ficha blanca -> un grupo de tamano 1.
        run("Ficha blanca aislada (E5)",
                Map.of("E5", 1),
                List.of(1), List.of());

        // 3. Dos blancas consecutivas en la misma columna -> un grupo de 2.
        //    (celdas consecutivas de una columna son adyacentes en cualquier
        //     lectura hexagonal de este tablero)
        run("Par vertical blanco (E4,E5)",
                Map.of("E4", 1, "E5", 1),
                List.of(2), List.of());

        // 4. Tres blancas consecutivas en columna -> un grupo de 3.
        run("Trio vertical blanco (E4,E5,E6)",
                Map.of("E4", 1, "E5", 1, "E6", 1),
                List.of(3), List.of());

        // 5. Dos grupos blancos separados -> {2, 2}.
        run("Dos grupos blancos separados (E4,E5 | G2,G3)",
                Map.of("E4", 1, "E5", 1, "G2", 1, "G3", 1),
                List.of(2, 2), List.of());

        // 6. Blanca y negra adyacentes -> un grupo de 1 por bando.
        run("Blanca y negra adyacentes (E5=W, E6=B)",
                Map.of("E5", 1, "E6", 2),
                List.of(1), List.of(1));

        // 7. Ficha en el borde real que "toca" celdas fantasma (A7 no existe).
        //    Esperado: no debe lanzar excepcion y debe dar un grupo de 1.
        run("Ficha en borde con vecinos fantasma (B6)",
                Map.of("B6", 1),
                List.of(1), List.of());

        // 8. Esquina.
        run("Esquina (A1)",
                Map.of("A1", 1),
                List.of(1), List.of());

        System.out.println();
        System.out.println("=====================================");
        System.out.println("  PASS: " + passed + "   FAIL: " + failed);
        System.out.println("=====================================");
        if (failed > 0) {
            System.out.println("calculateGroups() NO pasa las comprobaciones. Ver pistas al final del fichero.");
        }
    }

    // ------------------------------------------------------------------

    @SuppressWarnings("unchecked")
    private static void run(String nombre, Map<String, Integer> fichas,
                            List<Integer> esperadoBlancas, List<Integer> esperadoNegras) {
        try {
            BoardGame game = new BoardGame();

            Field boardField = BoardGame.class.getDeclaredField("Board");
            boardField.setAccessible(true);
            Map<String, Integer> board = (Map<String, Integer>) boardField.get(game);

            // Reset a 0 y colocar las fichas del escenario.
            for (String k : board.keySet()) board.put(k, 0);
            for (Map.Entry<String, Integer> e : fichas.entrySet()) {
                if (!board.containsKey(e.getKey())) {
                    throw new IllegalStateException("Celda inexistente en el escenario: " + e.getKey());
                }
                board.put(e.getKey(), e.getValue());
            }

            game.calculateGroups();

            List<Integer> blancas = drain(game, "whiteTeam");
            List<Integer> negras  = drain(game, "blackTeam");

            List<Integer> expW = new ArrayList<>(esperadoBlancas); Collections.sort(expW);
            List<Integer> expB = new ArrayList<>(esperadoNegras);  Collections.sort(expB);

            boolean ok = blancas.equals(expW) && negras.equals(expB);
            if (ok) {
                passed++;
                System.out.printf("PASS  %-45s W=%s B=%s%n", nombre, blancas, negras);
            } else {
                failed++;
                System.out.printf("FAIL  %-45s%n", nombre);
                System.out.printf("        esperado  W=%s B=%s%n", expW, expB);
                System.out.printf("        obtenido  W=%s B=%s%n", blancas, negras);
            }
        } catch (Throwable t) {
            failed++;
            System.out.printf("FAIL  %-45s  -> excepcion: %s%n", nombre, t);
        }
    }

    @SuppressWarnings("unchecked")
    private static List<Integer> drain(BoardGame game, String fieldName) throws Exception {
        Field f = BoardGame.class.getDeclaredField(fieldName);
        f.setAccessible(true);
        Collection<Integer> q = (Collection<Integer>) f.get(game);
        List<Integer> list = new ArrayList<>(q);
        Collections.sort(list);
        return list;
    }
}

/*
 * ------------------------------------------------------------------
 *  PISTAS (si algun escenario falla)
 * ------------------------------------------------------------------
 *
 *  1) TAMANO DEL GRUPO / off-by-one
 *     'count' empieza en 0 y solo se incrementa al anadir un vecino nuevo.
 *     La celda semilla (la del bucle externo) nunca se cuenta.
 *     -> Un grupo de N se reporta como N-1; una ficha aislada como 0.
 *     Mira donde inicializas 'count' y cuando lo incrementas respecto a
 *     cuando haces q.add(...) / visited.add(...).
 *
 *  2) VECINOS EN LA MISMA COLUMNA (mismo 'file')
 *     Positions solo tiene desplazamientos con columna +-1
 *     ({-1,-1},{-1,1},{-1,0},{1,0},{1,-1},{1,1}).
 *     No hay {0,-1} ni {0,+1}, asi que E4 y E5 nunca se conectan.
 *     En un tablero hex con columnas de longitud creciente/decreciente,
 *     las celdas consecutivas de una columna SON adyacentes.
 *
 *  3) LOS 6 VECINOS NO SON FIJOS EN TODO EL TABLERO
 *     El tablero crece de A a E y decrece de E a I. La alineacion de filas
 *     entre columnas cambia segun el lado:
 *       - lado creciente (col+1 anade fila): vecinos col+1 en filas {0, +1}
 *                                            vecinos col-1 en filas {-1, 0}
 *       - lado decreciente (col+1 quita fila): vecinos col+1 en filas {-1, 0}
 *                                              vecinos col-1 en filas {0, +1}
 *     Un unico array Positions no puede ser correcto para las dos mitades.
 *     Ademas faltan siempre los 2 vecinos verticales {0,-1},{0,+1}.
 *
 *  4) NullPointerException con celdas fantasma
 *     El rango de chars (A..I, 1..9) admite claves que no existen en Board
 *     (p.ej. A7, B8, I6...). 'Board.get(state) == color' desempaqueta un
 *     Integer que puede ser null -> NPE.
 *     Comprueba existencia antes de comparar:  usa Board.getOrDefault(state, -1)
 *     o  if (!Board.containsKey(state)) continue;
 *
 *  5) COMPARACION DE ENTEROS
 *     'Board.get(state) == color' funciona por autounboxing solo si no es
 *     null. Aun asi, es mas seguro comparar int con int explicitamente
 *     tras garantizar que la celda existe.
 *
 *  6) 'count' cuenta ARISTAS, no NODOS
 *     Se incrementa dentro del for de vecinos cada vez que se descubre uno
 *     nuevo. Como BFS descubre cada nodo una sola vez, coincide con
 *     (nodos - 1), pero conviene contar nodos al sacarlos de la cola
 *     (o inicializar count = 1 para la semilla).
 *
 *  7) rama 'else visited.add(Key)'
 *     No es un bug grave, pero marcar como visitadas las celdas vacias es
 *     innecesario y confunde: el filtro 'value != 0' ya las excluye.
 */
