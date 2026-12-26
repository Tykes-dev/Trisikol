package com.trisikol.test;

import org.springframework.test.context.DynamicPropertyRegistry;

/** Test-only opt-in; refuse real/cloud databases before Spring creates its datasource. */
public final class DisposableMysql {
    private DisposableMysql() {}
    public static void register(DynamicPropertyRegistry properties) {
        String input=System.getenv("TRISIKOL_CONTRACT_URL");
        if(input==null||input.isBlank()) return; // Existing H2 regression configuration.
        if(!input.matches("jdbc:mysql://127\\.0\\.0\\.1:[0-9]{1,5}/trisikol_contract_[a-f0-9]{12}"))
            throw new IllegalArgumentException("Flow tests refuse non-loopback or non-disposable databases.");
        String user=System.getenv("TRISIKOL_CONTRACT_USER"),password=System.getenv("TRISIKOL_CONTRACT_PASSWORD");
        if(!"trisikol_test".equals(user)||password==null||password.isBlank())
            throw new IllegalArgumentException("Use the disposable MySQL runner.");
        // TLS exception is limited to this isolated loopback container. No production configuration changes.
        properties.add("spring.datasource.url",()->input+"?sslMode=DISABLED&allowPublicKeyRetrieval=true&connectionTimeZone=UTC&forceConnectionTimeZoneToSession=true");
        properties.add("spring.datasource.username",()->user);
        properties.add("spring.datasource.password",()->password);
        properties.add("spring.datasource.driver-class-name",()->"com.mysql.cj.jdbc.Driver");
        properties.add("spring.flyway.clean-disabled",()->"true");
        properties.add("spring.flyway.baseline-on-migrate",()->"false");
    }
}
