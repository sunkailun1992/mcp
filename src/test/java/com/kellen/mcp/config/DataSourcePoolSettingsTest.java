package com.kellen.mcp.config;

import com.alibaba.druid.pool.DruidDataSource;
import com.alibaba.druid.spring.boot4.autoconfigure.DruidDataSourceAutoConfigure;
import com.baomidou.dynamic.datasource.DynamicRoutingDataSource;
import com.baomidou.dynamic.datasource.ds.ItemDataSource;
import com.baomidou.dynamic.datasource.spring.boot.autoconfigure.DynamicDataSourceAutoConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.io.FileSystemResource;

import javax.sql.DataSource;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 本仓库 {@code application.yml} 的连接池设置：用服务启动时的同一套自动配置（dynamic-datasource 加 Druid）建出 master、gray 两个池再核对。
 * 池设成懒加载、关掉 Seata 代理，不连数据库；库地址与账号本来在 Nacos，这里用不可达的合成值。
 * 连接池参数按约定只写在本仓库，Nacos 的 {@code mcp-spring.yaml} 若另写同名键会盖过这里，不在本用例范围。
 */
class DataSourcePoolSettingsTest {

    /** 不可达的合成地址；懒加载时不会去连。 */
    private static final String UNREACHABLE = "jdbc:postgresql://127.0.0.1:1/fleet_pg_test_none";

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(DynamicDataSourceAutoConfiguration.class, DruidDataSourceAutoConfigure.class))
            .withInitializer(context -> addApplicationYaml(context.getEnvironment()))
            .withPropertyValues(connection("master"))
            .withPropertyValues(connection("gray"))
            .withPropertyValues("spring.datasource.dynamic.lazy=true", "spring.datasource.dynamic.seata=false");

    /**
     * 借连接最多等 1000 毫秒（服务间熔断限流设计稿）：比网关等这次调用的 9 秒短，连接池被占满时本服务先放弃，
     * 不替已经走掉的调用方占着线程。Druid 的 -1 表示一直等。
     */
    @Test
    void everyPoolGivesUpWaitingForAConnectionAfterOneSecond() {
        runner.run(context -> {
            assertThat(context).hasNotFailed();
            Map<String, DataSource> pools = context.getBean(DynamicRoutingDataSource.class).getDataSources();
            assertThat(pools).containsOnlyKeys("master", "gray");
            assertThat(pools).allSatisfy((name, pool) -> {
                assertThat(pool).as(name).isInstanceOf(ItemDataSource.class);
                DataSource real = ((ItemDataSource) pool).getRealDataSource();
                assertThat(real).as(name).isInstanceOf(DruidDataSource.class);
                assertThat(((DruidDataSource) real).getMaxWait()).as(name).isEqualTo(1000L);
            });
        });
    }

    /** 一个池的合成连接参数（真实值在 Nacos）。 */
    private static String[] connection(String pool) {
        String prefix = "spring.datasource.dynamic.datasource." + pool + ".";
        return new String[] {prefix + "url=" + UNREACHABLE, prefix + "username=fixture", prefix + "password=synthetic-fixture",
                prefix + "driver-class-name=org.postgresql.Driver"};
    }

    /** 直接读源码目录里的文件，测试资源里的同名文件挡不住它；排在最后，上面写的合成值优先。 */
    private static void addApplicationYaml(ConfigurableEnvironment environment) {
        try {
            new YamlPropertySourceLoader().load("application.yml", new FileSystemResource("src/main/resources/application.yml"))
                    .forEach(environment.getPropertySources()::addLast);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
