package com.hewei.hzyjy.xunzhi.mcp.configuration;

import org.springframework.beans.BeansException;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.stereotype.Component;

import java.util.Set;

/**
 * Makes Spring AI MCP client beans lazy so a missing/unreachable Tavily server does
 * not prevent the admin application from starting. MCP errors are then caught in
 * {@code McpAwareContextEnricher} and fall back to an empty context.
 */
@Component
public class McpLazyBeanInitializationPostProcessor implements BeanFactoryPostProcessor {

    private static final Set<String> LAZY_BEAN_NAMES = Set.of(
            "mcpSyncClients",
            "mcpToolCallbacks"
    );

    @Override
    public void postProcessBeanFactory(ConfigurableListableBeanFactory beanFactory) throws BeansException {
        for (String beanName : beanFactory.getBeanDefinitionNames()) {
            if (!LAZY_BEAN_NAMES.contains(beanName)) {
                continue;
            }
            BeanDefinition definition = beanFactory.getBeanDefinition(beanName);
            if (!definition.isLazyInit()) {
                definition.setLazyInit(true);
            }
        }
    }
}
