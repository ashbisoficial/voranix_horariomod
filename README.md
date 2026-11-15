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
(con avisos 5 y 1 minuto antes). Mensajes y avisos editables en `config/horarioserver.json`.
Por defecto viene DESACTIVADO hasta que hagas `/horario on`.
