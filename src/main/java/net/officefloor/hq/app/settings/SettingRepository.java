package net.officefloor.hq.app.settings;

import org.springframework.data.jpa.repository.JpaRepository;

public interface SettingRepository extends JpaRepository<Setting, Setting.Key> {
}
