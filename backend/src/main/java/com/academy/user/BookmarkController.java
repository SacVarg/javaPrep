package com.academy.user;

import com.academy.common.PageResponse;
import com.academy.common.enums.EntityType;
import com.academy.user.BookmarkService.BookmarkItem;
import com.academy.user.BookmarkService.BookmarkRequest;
import com.academy.user.BookmarkService.NoteItem;
import com.academy.user.BookmarkService.NoteRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
@Tag(name = "Bookmarks & Notes")
public class BookmarkController {

    private final BookmarkService bookmarkService;

    @GetMapping("/bookmarks")
    @Operation(summary = "List bookmarks, optionally filtered by type or title")
    public PageResponse<BookmarkItem> listBookmarks(@AuthenticationPrincipal User user,
                                                    @RequestParam(required = false) EntityType entityType,
                                                    @RequestParam(required = false) String search,
                                                    @RequestParam(defaultValue = "0") int page,
                                                    @RequestParam(defaultValue = "20") int size) {
        return bookmarkService.listBookmarks(user.getId(), entityType, search, page, size);
    }

    @PostMapping("/bookmarks")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Bookmark a question, coding problem, system design problem, scenario, SQL exercise or resource")
    public BookmarkItem addBookmark(@AuthenticationPrincipal User user, @RequestBody BookmarkRequest request) {
        return bookmarkService.addBookmark(user.getId(), request.entityType(), request.entityId());
    }

    @DeleteMapping("/bookmarks/{entityType}/{entityId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void removeBookmark(@AuthenticationPrincipal User user, @PathVariable EntityType entityType,
                               @PathVariable Long entityId) {
        bookmarkService.removeBookmark(user.getId(), entityType, entityId);
    }

    @GetMapping("/notes")
    @Operation(summary = "List personal notes")
    public PageResponse<NoteItem> listNotes(@AuthenticationPrincipal User user,
                                            @RequestParam(required = false) String search,
                                            @RequestParam(defaultValue = "0") int page,
                                            @RequestParam(defaultValue = "20") int size) {
        return bookmarkService.listNotes(user.getId(), search, page, size);
    }

    @PutMapping("/notes")
    @Operation(summary = "Create or update a private note. Blank content deletes the note.")
    public ResponseEntity<NoteItem> upsertNote(@AuthenticationPrincipal User user, @RequestBody NoteRequest request) {
        return bookmarkService.upsertNote(user.getId(), request.entityType(), request.entityId(), request.content())
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.noContent().build());
    }

    @DeleteMapping("/notes/{entityType}/{entityId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteNote(@AuthenticationPrincipal User user, @PathVariable EntityType entityType,
                           @PathVariable Long entityId) {
        bookmarkService.deleteNote(user.getId(), entityType, entityId);
    }
}
