package de.cau.cs.kieler.kicooo.model;

import de.cau.cs.kieler.kicooo.Utils;

public record ForSpec(String indexVar, int from, int to) {

    static ForSpec fromJson(mjson.Json json) {
        String indexVar = Utils.getRequiredJsonStringByKey(json, "indexVar", "ForSpec");
        int from = Utils.getRequiredJsonIntByKey(json, "from", "ForSpec");
        int to = Utils.getRequiredJsonIntByKey(json, "to", "ForSpec");
        return new ForSpec(indexVar, from, to);
    }
    
}
