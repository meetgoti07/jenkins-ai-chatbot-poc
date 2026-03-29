package io.jenkins.plugins.aiassistant;

import static org.junit.jupiter.api.Assertions.assertNotNull;

import hudson.ExtensionList;
import org.junit.jupiter.api.Test;
import org.jvnet.hudson.test.JenkinsRule;
import org.jvnet.hudson.test.junit.jupiter.WithJenkins;

@WithJenkins
class SidecarManagerTest {

    @Test
    void pluginLoadsAndRegistersExtensions(JenkinsRule j) {
        assertNotNull(
                ExtensionList.lookupSingleton(SidecarManager.class), "SidecarManager extension should be registered");
        assertNotNull(
                ExtensionList.lookupSingleton(ChatProxyAction.class), "ChatProxyAction extension should be registered");
        assertNotNull(
                ExtensionList.lookupSingleton(AiAssistantManagementLink.class),
                "AiAssistantManagementLink extension should be registered");
        assertNotNull(
                ExtensionList.lookupSingleton(PythonNotFoundMonitor.class),
                "PythonNotFoundMonitor extension should be registered");
    }
}
