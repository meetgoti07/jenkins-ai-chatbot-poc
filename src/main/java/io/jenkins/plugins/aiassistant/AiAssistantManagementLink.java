package io.jenkins.plugins.aiassistant;

import hudson.Extension;
import hudson.model.ManagementLink;

@Extension
public class AiAssistantManagementLink extends ManagementLink {

    @Override
    public String getIconFileName() {
        return "symbol-terminal";
    }

    @Override
    public String getDisplayName() {
        return "AI Assistant Sidecar";
    }

    @Override
    public String getDescription() {
        return "Monitor the AI assistant sidecar process and test the proxy path.";
    }

    @Override
    public String getUrlName() {
        return "ai-assistant";
    }

    @Override
    public Category getCategory() {
        return Category.TOOLS;
    }
}
