package com.smartwms.config;

import com.smartwms.mapper.Db;
import javax.sql.DataSource;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.*;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;

@Configuration
@Profile("dev")
public class Seed {

  @Bean
  ApplicationRunner initializeDemo(Db db, DataSource ds) {
    return args -> {
      if (db.num("select count(*) from sys_role") == 0) {
        var script = new ResourceDatabasePopulator(new ClassPathResource("db/data.sql"));
        script.setSqlScriptEncoding("UTF-8");
        script.execute(ds);
      }
      var store = new ResourceDatabasePopulator(new ClassPathResource("db/store.sql"));
      store.setSqlScriptEncoding("UTF-8");
      store.execute(ds);
    };
  }
}
