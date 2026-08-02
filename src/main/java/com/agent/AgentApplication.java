package com.agent;

import com.agent.app.AgentBootstrap;

public class AgentApplication {

    public static void main(String[] args) {
        try {
            new AgentBootstrap().start();

        } catch (Exception e) {
            System.err.println(
                    "✗ Fatal error: " + e.getMessage()
            );
            e.printStackTrace();
        }
    }
}