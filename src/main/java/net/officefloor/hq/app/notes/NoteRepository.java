package net.officefloor.hq.app.notes;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface NoteRepository extends JpaRepository<Note, Long> {

    /** The sheet's notes, newest first. */
    List<Note> findBySheetIdOrderByIdDesc(String sheetId);
}
