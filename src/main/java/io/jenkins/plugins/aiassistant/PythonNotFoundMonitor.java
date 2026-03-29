package io.jenkins.plugins.aiassistant;

import hudson.Extension;
import hudson.ExtensionList;
import hudson.model.AdministrativeMonitor;

@Extension
public class PythonNotFoundMonitor extends AdministrativeMonitor {

    private volatile boolean activated;

    public static PythonNotFoundMonitor get() {
        return ExtensionList.lookupSingleton(PythonNotFoundMonitor.class);
    }

    @Override
    public boolean isActivated() {
        return activated;
    }

    public void activate() {
        this.activated = true;
    }

    public void deactivate() {
        this.activated = false;
    }

    @Override
    public String getDisplayName() {
        return "AI Assistant - Python Not Found";
    }
}
