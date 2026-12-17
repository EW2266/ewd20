package io.github.ew2266.d20.rules.combat;

import io.github.ew2266.d20.rules.dice.Rng;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/** Test Rng returning scripted faces in order; records the die sizes asked for. */
final class ScriptedRng implements Rng {
    private final Deque<Integer> faces = new ArrayDeque<>();
    final List<Integer> sidesAsked = new ArrayList<>();

    ScriptedRng(int... faces) {
        for (int f : faces) this.faces.add(f);
    }

    @Override
    public int roll(int sides) {
        sidesAsked.add(sides);
        if (faces.isEmpty()) throw new IllegalStateException("ScriptedRng exhausted");
        return faces.poll();
    }

    boolean exhausted() {
        return faces.isEmpty();
    }
}
