package com.example.demo.config;

import com.example.demo.model.Banda;
import com.example.demo.model.Local;
import com.example.demo.model.Usuario;
import com.example.demo.model.UsuarioLocal;
import com.example.demo.repository.BandaRepository;
import com.example.demo.repository.LocalRepository;
import com.example.demo.repository.UsuarioLocalRepository;
import com.example.demo.repository.UsuarioRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.FileSystemResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import javax.sql.DataSource;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

/** Los scripts de db/2026-11-direct-membership, sobre H2. */
// Base de datos propia: los scripts afectan a todas las filas
@SpringBootTest(properties = {
        "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect",
        "spring.datasource.url=jdbc:h2:mem:direct-membership;DB_CLOSE_DELAY=-1"
})
@ActiveProfiles("test")
class DirectMembershipMigrationTest {

    private static final Path SCRIPTS = Path.of("db/2026-11-direct-membership");

    @MockitoBean
    private JavaMailSender mailSender;

    @Autowired private UsuarioRepository usuarioRepository;
    @Autowired private LocalRepository localRepository;
    @Autowired private BandaRepository bandaRepository;
    @Autowired private UsuarioLocalRepository usuarioLocalRepository;
    @Autowired private DataSource dataSource;
    @Autowired private JdbcTemplate jdbc;

    @Test
    void addsAdminsAndBandMembersOnceAfterAReadOnlyReview() throws IOException {
        Usuario admin = user("admin");
        Usuario member = user("member");
        Usuario bandOnly = user("band-only");
        Usuario outsider = user("outsider");
        Local space = localRepository.save(new Local("Space", admin));
        usuarioLocalRepository.save(new UsuarioLocal(member, space));
        // Dos bandas con la misma persona: solo debe añadirse una vez
        band("One", space, member, bandOnly, admin);
        band("Two", space, bandOnly);

        List<Map<String, Object>>[] review = review();
        assertThat(review[0]).extracting(r -> r.get("usuario_id"), r -> r.get("banda"))
                .containsExactlyInAnyOrder(tuple(admin.getId(), ""),
                        tuple(bandOnly.getId(), "One"), tuple(bandOnly.getId(), "Two"));
        assertThat(review[1]).extracting(r -> r.get("usuario_id")).containsExactly(member.getId());
        assertThat(memberIds()).containsExactly(member.getId());

        ResourceDatabasePopulator apply =
                new ResourceDatabasePopulator(new FileSystemResource(SCRIPTS.resolve("2-apply.sql")));
        apply.execute(dataSource);
        apply.execute(dataSource);

        assertThat(memberIds()).containsExactlyInAnyOrder(admin.getId(), member.getId(), bandOnly.getId())
                .doesNotContain(outsider.getId());
        assertThat(review()[0]).isEmpty();
    }

    /** Resultado de las dos consultas de 1-review.sql. */
    @SuppressWarnings("unchecked")
    private List<Map<String, Object>>[] review() throws IOException {
        String sql = Files.readString(SCRIPTS.resolve("1-review.sql")).replaceAll("(?m)^--.*$", "");
        return Arrays.stream(sql.split(";"))
                .map(String::strip)
                .filter(statement -> !statement.isEmpty())
                .map(statement -> {
                    assertThat(statement).startsWith("SELECT");
                    return jdbc.queryForList(statement);
                })
                .toArray(List[]::new);
    }

    private List<Long> memberIds() {
        return jdbc.queryForList("SELECT usuario_id FROM usuario_local", Long.class);
    }

    private Usuario user(String name) {
        return usuarioRepository.save(new Usuario(name, "Test", name + "@local407.test", "x"));
    }

    private void band(String name, Local space, Usuario... members) {
        Banda band = new Banda(name, space);
        band.setMiembros(new HashSet<>(Set.of(members)));
        bandaRepository.save(band);
    }
}
