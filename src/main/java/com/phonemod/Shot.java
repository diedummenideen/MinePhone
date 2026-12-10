package com.phonemod;

import java.util.function.IntBinaryOperator;

/** Kopie des Spielbilds; px liefert ARGB für (x, y). Der Empfänger muss close() aufrufen. */
public record Shot(int w, int h, IntBinaryOperator px, Runnable close) {}
