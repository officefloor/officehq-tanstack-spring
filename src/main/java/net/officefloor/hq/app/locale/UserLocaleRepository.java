package net.officefloor.hq.app.locale;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UserLocaleRepository extends JpaRepository<UserLocale, Long> {

    Optional<UserLocale> findBySheetIdAndUserName(String sheetId, String userName);
}
