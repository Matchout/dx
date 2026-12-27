package com.dcard.lite;

import java.util.ArrayList;
import org.json.JSONObject;

final class FeedPage {
    final ArrayList<JSONObject> posts = new ArrayList<>();
    String next;

    FeedPage(String next) { this.next = next; }
}
