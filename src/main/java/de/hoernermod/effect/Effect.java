package de.hoernermod.effect;

public interface Effect {
    /** Einmal pro Server-Tick. Gibt false zurück, wenn der Effekt fertig ist. */
    boolean tick();

    /** Beim Stoppen des Servers: Welt sofort wieder in Ordnung bringen. */
    default void abort() {}
}
