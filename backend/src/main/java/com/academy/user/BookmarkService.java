package com.academy.user;

import com.academy.common.ApiException;
import com.academy.common.PageResponse;
import com.academy.common.enums.EntityType;
import com.academy.user.EntityTitleResolver.ResolvedEntity;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

@Service
public class BookmarkService {

    public record BookmarkRequest(EntityType entityType, Long entityId) {
    }

    public record NoteRequest(EntityType entityType, Long entityId, String content) {
    }

    public record BookmarkItem(Long id, EntityType entityType, Long entityId, String title, String subtitle,
                               String slug, String difficulty, String externalUrl, Instant createdAt) {
    }

    public record NoteItem(Long id, EntityType entityType, Long entityId, String title, String subtitle,
                           String slug, String externalUrl, String content, Instant updatedAt) {
    }

    private final BookmarkRepository bookmarkRepository;
    private final PersonalNoteRepository noteRepository;
    private final EntityTitleResolver titleResolver;

    public BookmarkService(BookmarkRepository bookmarkRepository, PersonalNoteRepository noteRepository,
                           EntityTitleResolver titleResolver) {
        this.bookmarkRepository = bookmarkRepository;
        this.noteRepository = noteRepository;
        this.titleResolver = titleResolver;
    }

    @Transactional
    public BookmarkItem addBookmark(Long userId, EntityType type, Long entityId) {
        if (type == null || entityId == null) {
            throw ApiException.badRequest("INVALID_BOOKMARK", "entityType and entityId are required");
        }
        ResolvedEntity resolved = titleResolver.resolve(type, entityId);
        Bookmark bookmark = bookmarkRepository.findByUserIdAndEntityTypeAndEntityId(userId, type, entityId)
                .orElseGet(() -> {
                    Bookmark b = new Bookmark();
                    b.setUserId(userId);
                    b.setEntityType(type);
                    b.setEntityId(entityId);
                    return bookmarkRepository.save(b);
                });
        return toItem(bookmark, resolved);
    }

    @Transactional
    public void removeBookmark(Long userId, EntityType type, Long entityId) {
        bookmarkRepository.findByUserIdAndEntityTypeAndEntityId(userId, type, entityId)
                .ifPresent(bookmarkRepository::delete);
    }

    @Transactional(readOnly = true)
    public PageResponse<BookmarkItem> listBookmarks(Long userId, EntityType type, String search, int page, int size) {
        List<Bookmark> bookmarks = type == null
                ? bookmarkRepository.findByUserIdOrderByCreatedAtDesc(userId)
                : bookmarkRepository.findByUserIdAndEntityTypeOrderByCreatedAtDesc(userId, type);
        String needle = search == null ? "" : search.trim().toLowerCase(Locale.ROOT);
        List<BookmarkItem> items = new ArrayList<>();
        for (Bookmark bookmark : bookmarks) {
            ResolvedEntity resolved;
            try {
                resolved = titleResolver.resolve(bookmark.getEntityType(), bookmark.getEntityId());
            } catch (ApiException ex) {
                continue; // entity was removed from content
            }
            if (needle.isEmpty() || resolved.key().toLowerCase(Locale.ROOT).contains(needle)) {
                items.add(toItem(bookmark, resolved));
            }
        }
        return PageResponse.slice(items, page, size);
    }

    @Transactional(readOnly = true)
    public PageResponse<NoteItem> listNotes(Long userId, String search, int page, int size) {
        String needle = search == null ? "" : search.trim().toLowerCase(Locale.ROOT);
        List<NoteItem> items = new ArrayList<>();
        for (PersonalNote note : noteRepository.findByUserIdOrderByUpdatedAtDesc(userId)) {
            ResolvedEntity resolved;
            try {
                resolved = titleResolver.resolve(note.getEntityType(), note.getEntityId());
            } catch (ApiException ex) {
                continue;
            }
            if (needle.isEmpty() || resolved.key().toLowerCase(Locale.ROOT).contains(needle)
                    || note.getContent().toLowerCase(Locale.ROOT).contains(needle)) {
                items.add(new NoteItem(note.getId(), note.getEntityType(), note.getEntityId(), resolved.title(),
                        resolved.subtitle(), resolved.slug(), resolved.externalUrl(), note.getContent(), note.getUpdatedAt()));
            }
        }
        items.sort(Comparator.comparing(NoteItem::updatedAt).reversed());
        return PageResponse.slice(items, page, size);
    }

    @Transactional
    public Optional<NoteItem> upsertNote(Long userId, EntityType type, Long entityId, String content) {
        if (type == null || entityId == null) {
            throw ApiException.badRequest("INVALID_NOTE", "entityType and entityId are required");
        }
        ResolvedEntity resolved = titleResolver.resolve(type, entityId);
        Optional<PersonalNote> existing = noteRepository.findByUserIdAndEntityTypeAndEntityId(userId, type, entityId);
        String trimmed = content == null ? "" : content.trim();
        if (trimmed.isEmpty()) {
            existing.ifPresent(noteRepository::delete);
            return Optional.empty();
        }
        if (trimmed.length() > 5000) {
            throw ApiException.badRequest("NOTE_TOO_LONG", "Notes are limited to 5000 characters");
        }
        PersonalNote note = existing.orElseGet(() -> {
            PersonalNote n = new PersonalNote();
            n.setUserId(userId);
            n.setEntityType(type);
            n.setEntityId(entityId);
            n.setCreatedAt(Instant.now());
            return n;
        });
        note.setContent(trimmed);
        note.setUpdatedAt(Instant.now());
        note = noteRepository.save(note);
        return Optional.of(new NoteItem(note.getId(), note.getEntityType(), note.getEntityId(), resolved.title(),
                resolved.subtitle(), resolved.slug(), resolved.externalUrl(), note.getContent(), note.getUpdatedAt()));
    }

    @Transactional
    public void deleteNote(Long userId, EntityType type, Long entityId) {
        noteRepository.findByUserIdAndEntityTypeAndEntityId(userId, type, entityId).ifPresent(noteRepository::delete);
    }

    private BookmarkItem toItem(Bookmark bookmark, ResolvedEntity resolved) {
        return new BookmarkItem(bookmark.getId(), bookmark.getEntityType(), bookmark.getEntityId(), resolved.title(),
                resolved.subtitle(), resolved.slug(), resolved.difficulty(), resolved.externalUrl(), bookmark.getCreatedAt());
    }
}
