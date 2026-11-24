# Horario Server (Forge 1.20.1, solo servidor)

Compilar (necesita Java 17 y acceso a internet):

    gradle build   (Gradle 8.1+; o copia estas carpetas src/ a un MDK de Forge 1.20.1 y usa ./gradlew build)

El jar queda en `build/libs/horarioserver-1.0.0.jar`. Ponerlo en la carpeta `mods/` del servidor.
Los jugadores NO necesitan instalarlo.

## Comandos (requieren OP nivel 2+, funcionan en consola)
- `/horario set 08:00 22:00`  abre 08:00, cierra 22:00 (24h, HH:mm)
- `/horario on` / `/horario off`  activa/desactiva la restricción
- `/horario zona America/Santiago`  zona horaria del horario
- `/horario estado`  muestra la configuración
- `/horario recargar`  relee `config/horarioserver.json`

Horarios que cruzan medianoche funcionan (ej. 18:00 a 04:00).
Fuera del horario: los OP entran siempre; los demás son expulsados al entrar y al llegar la hora de cierre
(con avisos configurables en `warnMinutes`, por defecto 10 y 5 minutos antes). Mensajes y avisos editables en
`config/horarioserver.json`. Por defecto viene DESACTIVADO hasta que hagas `/horario on`.

## Contador de cierre
Desde `countdownMinutes` minutos antes del cierre (30 por defecto), todos los jugadores sin OP ven un contador
regresivo mm:ss en la action bar (ej. "Cierra en 29:45"), que se actualiza cada segundo.
Además, en los minutos de `warnMinutes` (10 y 5 por defecto) aparece también una alerta grande en pantalla
(título + el mensaje de `closingMessage`), no solo en el chat.
Editable en `config/horarioserver.json`: `countdownMinutes` (0 desactiva el contador), `countdownPrefix`
(texto antes del tiempo) y `warnMinutes` (array de minutos en que se muestra la alerta de pantalla).

## Sala de espera
Con `/horario sala on`, los jugadores sin OP que entran quedan en una sala de espera: ciegos, sin poder moverse,
saltar, romper/poner bloques, interactuar ni recibir daño. En pantalla ven "Sala de espera: X/36 jugadores".
El staff ve el mismo contador. Cuando el staff ejecuta `/horario iniciar`, TODOS salen a la vez y vuelven a su posición.

- `/horario sala esperados 36`  total esperado (solo para mostrar X/36)
- `/horario sala pos`  guarda tu posición actual como sala (recomendado: una caja cerrada)
- `/horario iniciar`  habilita la entrada para todos
- `/horario sala off`  desactiva la sala y libera a todos

- `cinematicSeconds` y `startCommands` (en config/horarioserver.json): al hacer /horario iniciar se quita la ceguera, se ejecutan los comandos (tu cinemática) y los jugadores siguen quietos esos segundos; luego quedan libres a la vez.

El estado "ya habilitado hoy" se reinicia solo cada día a la hora de apertura. Quien entre después entra normal.

## Pantalla de espera con logos (resource pack)
Los logos se muestran con una fuente del resource pack. Copia la carpeta `assets/horarioserver` del zip
`horarioserver_pack.zip` dentro del resource pack que ya usa tu servidor (sin ella se verían cuadros).
Si no quieres logos, pon `"useLogos": false` en `config/horarioserver.json` y se mostrará solo texto.
