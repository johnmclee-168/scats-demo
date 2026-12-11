package dev.johnlee.scatsdemo.siteapi.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import dev.johnlee.scatsdemo.siteapi.domain.ConflictException;
import dev.johnlee.scatsdemo.siteapi.domain.InvalidRequestException;
import dev.johnlee.scatsdemo.siteapi.domain.Models.Actor;
import dev.johnlee.scatsdemo.siteapi.domain.Models.Note;
import dev.johnlee.scatsdemo.siteapi.domain.Models.Region;
import dev.johnlee.scatsdemo.siteapi.domain.Models.RegionHealth;
import dev.johnlee.scatsdemo.siteapi.domain.NotFoundException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Idempotent notes (replay, key reuse, concurrent race) and region use cases. */
class NoteAndRegionServiceTest {

  static final Instant T = Instant.parse("2026-12-10T00:00:00Z");
  static final Actor OP = new Actor("op", "operator");
  final NoteRepository notes = mock(NoteRepository.class);
  final SiteRepository sites = mock(SiteRepository.class);
  final RegionRepository regions = mock(RegionRepository.class);
  final AuditLog audit = mock(AuditLog.class);
  final NoteService noteService =
      new NoteService(notes, sites, audit, Clock.fixed(T, ZoneOffset.UTC));
  final RegionService regionService = new RegionService(regions, audit);

  @Test
  void add_firstRequestCreatesAndAudits() {
    when(notes.findByIdempotencyKey("key-12345")).thenReturn(Optional.empty());
    when(sites.exists("S")).thenReturn(true);
    var result = noteService.add("S", "key-12345", " hello ", OP);
    assertThat(result.created()).isTrue();
    assertThat(result.note().text()).isEqualTo("hello");
    assertThat(result.note().createdAt()).isEqualTo(T);
    assertThat(result.note().authorSub()).isEqualTo("op");
    assertThat(result.note().authorName()).isEqualTo("operator");
    verify(audit).record(eq("op"), eq("note.create"), eq("site:S"), any());
  }

  @Test
  void add_replayReturnsOriginalWithoutSecondAudit() {
    var original = new Note(UUID.randomUUID(), "S", "op", "op", "hello", T);
    when(notes.findByIdempotencyKey("key-12345")).thenReturn(Optional.of(original));
    var result = noteService.add("S", "key-12345", "hello", OP);
    assertThat(result.created()).isFalse();
    assertThat(result.note()).isEqualTo(original);
    verify(notes, never()).insert(any(), any());
    verify(audit, never()).record(any(), any(), any(), any());
  }

  @Test
  void add_keyReusedForDifferentRequestIsConflict() {
    when(notes.findByIdempotencyKey("key-12345"))
        .thenReturn(Optional.of(new Note(UUID.randomUUID(), "S", "op", "op", "other", T)));
    assertThatThrownBy(() -> noteService.add("S", "key-12345", "hello", OP))
        .isInstanceOf(ConflictException.class);
  }

  @Test
  void add_concurrentDuplicateReturnsWinner() {
    var winner = new Note(UUID.randomUUID(), "S", "op", "op", "hello", T);
    when(notes.findByIdempotencyKey("key-12345")).thenReturn(Optional.empty(), Optional.of(winner));
    when(sites.exists("S")).thenReturn(true);
    doThrow(new NoteRepository.DuplicateNoteException(null))
        .when(notes)
        .insert(any(), eq("key-12345"));
    var result = noteService.add("S", "key-12345", "hello", OP);
    assertThat(result.created()).isFalse();
    assertThat(result.note()).isEqualTo(winner);
  }

  @Test
  void add_andList_unknownSite() {
    when(notes.findByIdempotencyKey(any())).thenReturn(Optional.empty());
    assertThatThrownBy(() -> noteService.add("X", "key-12345", "hi", OP))
        .isInstanceOf(NotFoundException.class);
    assertThatThrownBy(() -> noteService.list("X")).isInstanceOf(NotFoundException.class);
    when(sites.exists("S")).thenReturn(true);
    when(notes.list("S", 100)).thenReturn(List.of());
    assertThat(noteService.list("S")).isEmpty();
  }

  @Test
  void regions_createValidatesAndAudits() {
    regionService.create("RX-1", " Test ", "admin");
    verify(regions).insert("RX-1", "Test");
    verify(audit).record("admin", "region.create", "region:RX-1", Map.of());
    assertThatThrownBy(() -> regionService.create("bad id", "n", "a"))
        .isInstanceOf(InvalidRequestException.class);
    assertThatThrownBy(() -> regionService.create("RX-2", " ", "a"))
        .isInstanceOf(InvalidRequestException.class);
    when(regions.exists("RX-3")).thenReturn(true);
    assertThatThrownBy(() -> regionService.create("RX-3", "n", "a"))
        .isInstanceOf(ConflictException.class);
    verify(regions, times(1)).insert(any(), any());
  }

  @Test
  void regions_listHealthDelete() {
    var region = new Region("R01", "n", "UP", null, 40);
    when(regions.list()).thenReturn(List.of(region));
    assertThat(regionService.list()).containsExactly(region);
    var health = new RegionHealth("R01", "UP", null, Map.of(), 0);
    when(regions.health("R01")).thenReturn(Optional.of(health));
    assertThat(regionService.health("R01")).isEqualTo(health);
    when(regions.health("RX")).thenReturn(Optional.empty());
    assertThatThrownBy(() -> regionService.health("RX")).isInstanceOf(NotFoundException.class);
    when(regions.delete("R01")).thenReturn(true);
    regionService.delete("R01", "a");
    assertThatThrownBy(() -> regionService.delete("RX", "a")).isInstanceOf(NotFoundException.class);
  }
}
