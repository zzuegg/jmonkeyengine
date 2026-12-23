/*
 * Copyright (c) 2009-2026 jMonkeyEngine
 * All rights reserved.
 *
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions are
 * met:
 *
 * * Redistributions of source code must retain the above copyright
 *   notice, this list of conditions and the following disclaimer.
 *
 * * Redistributions in binary form must reproduce the above copyright
 *   notice, this list of conditions and the following disclaimer in the
 *   documentation and/or other materials provided with the distribution.
 *
 * * Neither the name of 'jMonkeyEngine' nor the names of its contributors
 *   may be used to endorse or promote products derived from this software
 *   without specific prior written permission.
 *
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS
 * "AS IS" AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED
 * TO, THE IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR
 * PURPOSE ARE DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT OWNER OR
 * CONTRIBUTORS BE LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL,
 * EXEMPLARY, OR CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT LIMITED TO,
 * PROCUREMENT OF SUBSTITUTE GOODS OR SERVICES; LOSS OF USE, DATA, OR
 * PROFITS; OR BUSINESS INTERRUPTION) HOWEVER CAUSED AND ON ANY THEORY OF
 * LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY, OR TORT (INCLUDING
 * NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE OF THIS
 * SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
 */
package com.jme3.network.discovery;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;

/**
 * What players see about a game before they join it. Everybody can read it, so
 * it must not contain anything private.
 */
public final class GameInfo {

    /** The longest title, and the longest name and value of a property. */
    public static final int MAX_LENGTH = 64;
    /** The largest number of properties. */
    public static final int MAX_PROPERTIES = 16;

    private final String title;
    private final int players;
    private final int maxPlayers;
    private final Map<String, String> properties = new TreeMap<>();

    /**
     * Describes a game.
     *
     * @param title the name to show in a list. Longer ones than
     * {@link #MAX_LENGTH} are cut.
     * @param players how many players are in the game
     * @param maxPlayers how many players fit in the game, or 0 for no limit. A
     * full game refuses players, and doesn't tell them its address.
     */
    public GameInfo(String title, int players, int maxPlayers) {
        if (players < 0 || maxPlayers < 0) {
            throw new IllegalArgumentException("Not usable: " + players + " of " + maxPlayers + " players");
        }
        this.title = clean(title);
        this.players = players;
        this.maxPlayers = maxPlayers;
    }

    /**
     * Adds a property, such as the name of the track.
     *
     * @param name the name
     * @param value the value
     * @return this description
     */
    public GameInfo with(String name, String value) {
        if (properties.size() == MAX_PROPERTIES && !properties.containsKey(name)) {
            throw new IllegalArgumentException("Only " + MAX_PROPERTIES + " properties are possible");
        }
        GameInfo result = new GameInfo(title, players, maxPlayers);
        result.properties.putAll(properties);
        result.properties.put(clean(name), clean(value));
        return result;
    }

    /** Others may send anything. */
    private static String clean(String text) {
        StringBuilder result = new StringBuilder();
        text.codePoints().filter(c -> {
            int type = Character.getType(c);
            // line breaks, and characters that change the direction of the text around them
            return type != Character.CONTROL && type != Character.FORMAT && type != Character.SURROGATE
                    && type != Character.LINE_SEPARATOR && type != Character.PARAGRAPH_SEPARATOR;
        }).limit(MAX_LENGTH).forEach(result::appendCodePoint);
        return result.toString().trim();
    }

    /**
     * Returns the name to show in a list.
     *
     * @return the title, which another player may have written
     */
    public String getTitle() {
        return title;
    }

    /**
     * Returns how many players are in the game.
     *
     * @return the number of players
     */
    public int getPlayers() {
        return players;
    }

    /**
     * Returns how many players fit in the game.
     *
     * @return the number of players, or 0 if there is no limit
     */
    public int getMaxPlayers() {
        return maxPlayers;
    }

    /**
     * Returns whether nobody else can join.
     *
     * @return true if the game is full
     */
    public boolean isFull() {
        return maxPlayers > 0 && players >= maxPlayers;
    }

    /**
     * Returns a property.
     *
     * @param name the name
     * @return the value, or null if there is no such property
     */
    public String get(String name) {
        return properties.get(name);
    }

    /**
     * Returns all properties.
     *
     * @return an unmodifiable map
     */
    public Map<String, String> getProperties() {
        return Collections.unmodifiableMap(properties);
    }

    Map<String, Object> toMap() {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("title", title);
        map.put("players", players);
        map.put("max", maxPlayers);
        map.put("properties", properties);
        return map;
    }

    static GameInfo parse(Map<String, Object> map) {
        GameInfo result = new GameInfo(Json.string(map.get("title")), count(map.get("players")),
                count(map.get("max")));
        for (Map.Entry<String, Object> entry : Json.object(map.get("properties")).entrySet()) {
            if (result.properties.size() < MAX_PROPERTIES) {
                result.properties.put(clean(entry.getKey()), clean(Json.string(entry.getValue())));
            }
        }
        return result;
    }

    private static int count(Object value) {
        return (int) Math.max(0, Math.min(1_000_000, Json.number(value)));
    }

    @Override
    public String toString() {
        return title + " (" + players + '/' + maxPlayers + ") " + properties;
    }
}
