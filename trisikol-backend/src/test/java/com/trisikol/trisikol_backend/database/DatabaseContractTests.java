package com.trisikol.trisikol_backend.database;

import java.sql.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.*;
import static org.junit.jupiter.api.Assertions.*;

/** Same schema contracts on H2 or an explicitly isolated, disposable loopback MySQL. */
class DatabaseContractTests {
    private Connection db;
    private Flyway migrations;
    private static final AtomicInteger next=new AtomicInteger(1000);
    @BeforeEach void connect() throws Exception {
        String input=System.getenv("TRISIKOL_CONTRACT_URL"),url,user,password;
        boolean postgres = input != null && input.startsWith("jdbc:postgresql:");
        if(input==null||input.isBlank()) {
            url="jdbc:h2:mem:db-contract-"+UUID.randomUUID()+";MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1";user="sa";password="";
        } else {
            if(!input.matches("jdbc:(mysql|postgresql)://127\\.0\\.0\\.1:[0-9]{1,5}/trisikol_contract_[a-f0-9]{12}"))
                throw new IllegalArgumentException("Contracts refuse non-loopback or non-disposable databases.");
            user=System.getenv("TRISIKOL_CONTRACT_USER");password=System.getenv("TRISIKOL_CONTRACT_PASSWORD");
            if(!"trisikol_test".equals(user)||password==null||password.isBlank())throw new IllegalArgumentException("Use the disposable database test runner.");
            // Test-only loopback container, never the production datasource or Aiven.
            url=input+(postgres ? "?sslmode=disable" : "?sslMode=DISABLED&allowPublicKeyRetrieval=true");
        }
        migrations=Flyway.configure().dataSource(url,user,password).locations(postgres ? "classpath:db/postgresql" : "classpath:db/migration")
                .cleanDisabled(true).baselineOnMigrate(false).loggers("slf4j").load();
        migrations.migrate();
        db=DriverManager.getConnection(url,user,password);
    }
    @AfterEach void close() throws Exception {if(db!=null)db.close();}
    long scalar(String sql,Object...args)throws SQLException {
        try(var query=db.prepareStatement(sql)){bind(query,args);try(var rows=query.executeQuery()){assertTrue(rows.next());return rows.getLong(1);}}
    }
    void update(String sql,Object...args)throws SQLException {try(var query=db.prepareStatement(sql)){bind(query,args);query.executeUpdate();}}
    void bind(PreparedStatement query,Object[] args)throws SQLException {for(int i=0;i<args.length;i++)query.setObject(i+1,args[i]);}
    long account(String role)throws SQLException {
        String mobile=String.format("0917555%04d",next.getAndIncrement());
        try(var query=db.prepareStatement("INSERT INTO app_users(name,mobile,password_hash,role) VALUES ('Contract fixture',?,'synthetic-hash-not-login',?)",Statement.RETURN_GENERATED_KEYS)) {
            query.setString(1,mobile);query.setString(2,role);query.executeUpdate();try(var keys=query.getGeneratedKeys()){assertTrue(keys.next());return keys.getLong(1);}
        }
    }
    String quote(long owner)throws SQLException {
        String id=UUID.randomUUID().toString();
        update("INSERT INTO fare_quotes(id,owner_id,source,category,policy_id,pickup_lat,pickup_lng,dropoff_lat,dropoff_lng,pickup_label,dropoff_label,distance_km,raw_fare,discount_amount,matrix_fare,service_fee,total_fare,route_json,created_at,expires_at) SELECT ?,?,'APP','REGULAR',id,15,120,15.01,120.01,'Fixture','Fixture',1,40,0,40,1,41,'[]',CURRENT_TIMESTAMP,CURRENT_TIMESTAMP FROM fare_policies ORDER BY id LIMIT 1",id,owner);
        return id;
    }
    long ride(String quote,long passenger,long driver)throws SQLException {
        try(var query=db.prepareStatement("INSERT INTO rides(quote_id,passenger_id,driver_id,status,created_at,updated_at) VALUES (?,?,?,'COMPLETED',CURRENT_TIMESTAMP,CURRENT_TIMESTAMP)",Statement.RETURN_GENERATED_KEYS)) {
            bind(query,new Object[]{quote,passenger,driver});query.executeUpdate();try(var keys=query.getGeneratedKeys()){assertTrue(keys.next());return keys.getLong(1);}
        }
    }
    @Test void migrationsCreateExpectedTablesAndRemainRepeatable()throws Exception {
        migrations.migrate();
        Set<String> expected=Set.of("app_users","fare_policies","terminals","driver_profiles","queue_entries","fare_quotes","rides","ride_events","cash_ledger","notifications","password_resets","portfolio_test_accounts","owner_account_events","ride_feedback","account_avatars","account_email_tokens","account_security_events","flyway_schema_history");
        Set<String> actual=new HashSet<>();
        try(var query=db.createStatement();var rows=query.executeQuery("SELECT table_name FROM information_schema.tables WHERE table_schema = "+("MySQL".equals(db.getMetaData().getDatabaseProductName())?"DATABASE()":"'public'"))){while(rows.next())actual.add(rows.getString(1).toLowerCase(Locale.ROOT));}
        assertEquals(expected,actual);
        assertEquals(14,scalar("SELECT COUNT(*) FROM flyway_schema_history WHERE success=TRUE AND version IS NOT NULL"));
        long fresh=account("PASSENGER");
        assertEquals(0,scalar("SELECT COUNT(*) FROM app_users WHERE id=? AND password_change_required=TRUE",fresh));
    }
    @Test void uniqueMobilesAndRoleConstraintRejectDuplicatesAndInvalidRoles()throws Exception {
        long id=account("PASSENGER");
        assertThrows(SQLException.class,()->update("INSERT INTO app_users(name,mobile,password_hash,role) SELECT name,mobile,password_hash,role FROM app_users WHERE id=?",id));
        assertThrows(SQLException.class,()->account("SUPERUSER"));
        assertEquals(1,scalar("SELECT COUNT(*) FROM app_users WHERE id=?",id));
    }
    @Test void queueForeignKeyAndUniqueDriverPreventOrphansAndDuplicateMembership()throws Exception {
        long driver=account("DRIVER");update("INSERT INTO queue_entries(driver_id,joined_at) VALUES (?,CURRENT_TIMESTAMP)",driver);
        assertThrows(SQLException.class,()->update("INSERT INTO queue_entries(driver_id,joined_at) VALUES (?,CURRENT_TIMESTAMP)",driver));
        assertThrows(SQLException.class,()->update("INSERT INTO queue_entries(driver_id,joined_at) VALUES (99999999,CURRENT_TIMESTAMP)"));
        assertEquals(1,scalar("SELECT COUNT(*) FROM queue_entries WHERE driver_id=?",driver));
    }
    @Test void quoteAndCashUniquenessPreventDuplicateRidesAndPayouts()throws Exception {
        long passenger=account("PASSENGER"),driver=account("DRIVER");String quote=quote(passenger);long ride=ride(quote,passenger,driver);
        assertThrows(SQLException.class,()->ride(quote,passenger,driver));
        update("INSERT INTO cash_ledger(ride_id,driver_id,cash_collected,driver_net,platform_due,recorded_at) VALUES (?,?,41,40,1,CURRENT_TIMESTAMP)",ride,driver);
        assertThrows(SQLException.class,()->update("INSERT INTO cash_ledger(ride_id,driver_id,cash_collected,driver_net,platform_due,recorded_at) VALUES (?,?,41,40,1,CURRENT_TIMESTAMP)",ride,driver));
        assertEquals(1,scalar("SELECT COUNT(*) FROM cash_ledger WHERE ride_id=?",ride));
        assertEquals(0,scalar("SELECT COUNT(*) FROM cash_ledger WHERE ride_id=? AND cash_collected <> driver_net+platform_due",ride));
        assertThrows(SQLException.class,()->update("DELETE FROM app_users WHERE id=?",passenger));
    }
    @Test void feedbackConstraintsDistinguishSkipFromZeroAndRejectRepeatRatings()throws Exception {
        long passenger=account("PASSENGER"),driver=account("DRIVER");long ride=ride(quote(passenger),passenger,driver);
        assertThrows(SQLException.class,()->update("INSERT INTO ride_feedback(ride_id,stars,skipped,created_at) VALUES (?,0,FALSE,CURRENT_TIMESTAMP)",ride));
        assertThrows(SQLException.class,()->update("INSERT INTO ride_feedback(ride_id,stars,skipped,created_at) VALUES (?,5,TRUE,CURRENT_TIMESTAMP)",ride));
        update("INSERT INTO ride_feedback(ride_id,stars,skipped,created_at) VALUES (?,NULL,TRUE,CURRENT_TIMESTAMP)",ride);
        assertThrows(SQLException.class,()->update("INSERT INTO ride_feedback(ride_id,stars,skipped,created_at) VALUES (?,5,FALSE,CURRENT_TIMESTAMP)",ride));
    }
    @Test void verifiedEmailIsUniqueButPendingClaimsDoNotImplyOwnership()throws Exception {
        long a=account("PASSENGER"),b=account("PASSENGER");String email="contract-"+a+"@example.test";
        update("UPDATE app_users SET pending_email=? WHERE id=? OR id=?",email,a,b);
        assertEquals(2,scalar("SELECT COUNT(*) FROM app_users WHERE pending_email=? AND verified_email IS NULL",email));
        update("UPDATE app_users SET verified_email=? WHERE id=?",email,a);
        assertThrows(SQLException.class,()->update("UPDATE app_users SET verified_email=? WHERE id=?",email,b));
    }
    @Test void emailTokenUniquenessEnforcesOneOutstandingPurposePerAccount()throws Exception {
        long account=account("PASSENGER");String hash=String.format("%064d",account),other=String.format("%064d",account+100000);
        String sql="INSERT INTO account_email_tokens(token_hash,account_id,purpose,email_address,credential_version,created_at,expires_at) VALUES (?,?,'VERIFY','fixture@example.test',0,CURRENT_TIMESTAMP,CURRENT_TIMESTAMP)";
        update(sql,hash,account);assertThrows(SQLException.class,()->update(sql,other,account));
        assertEquals(1,scalar("SELECT COUNT(*) FROM account_email_tokens WHERE account_id=?",account));
    }
    @Test void recoveryRequestKeyIsUniquePerActorAndAuditDoesNotCascadeAway()throws Exception {
        long actor=account("ADMIN"),other=account("ADMIN"),target=account("PASSENGER");String key=UUID.randomUUID().toString();
        String sql="INSERT INTO account_security_events(actor_id,target_id,event_type,reason,occurred_at,request_key) VALUES (?,?,'ADMIN_PASSWORD_RESET','Contract fixture only',CURRENT_TIMESTAMP,?)";
        update(sql,actor,target,key);assertThrows(SQLException.class,()->update(sql,actor,target,key));update(sql,other,target,key);
        assertThrows(SQLException.class,()->update("DELETE FROM app_users WHERE id=?",target));
        assertEquals(2,scalar("SELECT COUNT(*) FROM account_security_events WHERE target_id=?",target));
    }
    @Test void rollbackPreservesAccountWhenLaterStatementFailsAndInjectionIsLiteral()throws Exception {
        long id=account("PASSENGER");db.setAutoCommit(false);
        try {
            update("UPDATE app_users SET name='Must roll back' WHERE id=?",id);
            assertThrows(SQLException.class,()->update("INSERT INTO queue_entries(driver_id,joined_at) VALUES (99999999,CURRENT_TIMESTAMP)"));
            db.rollback();
        }finally{db.setAutoCommit(true);}
        assertEquals(1,scalar("SELECT COUNT(*) FROM app_users WHERE id=? AND name='Contract fixture'",id));
        assertEquals(0,scalar("SELECT COUNT(*) FROM app_users WHERE mobile=?","' OR 1=1 --"));
        assertEquals(1,scalar("SELECT COUNT(*) FROM app_users WHERE id=?",id));
    }
}
