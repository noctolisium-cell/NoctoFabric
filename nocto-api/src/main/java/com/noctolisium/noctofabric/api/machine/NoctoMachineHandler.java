package com.noctolisium.noctofabric.api.machine;

/**
 * Обработчик тика для механизмов/машин контент-модов.
 * Возвращает {@code true}, если машина должна продолжать работу,
 * или {@code false}, чтобы мгновенно усыпить её (0 CPU) до следующего события wake().
 */
@FunctionalInterface
public interface NoctoMachineHandler {
    boolean tickMachine(MachineTickContext ctx);
}
