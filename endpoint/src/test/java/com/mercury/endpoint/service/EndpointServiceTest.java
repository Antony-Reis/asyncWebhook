package com.mercury.endpoint.service;

import com.mercury.endpoint.database.model.EndpointEntity;
import com.mercury.endpoint.database.repository.EndpointRepository;
import com.mercury.endpoint.exception.ConflictException;
import com.mercury.endpoint.exception.ResourceNotFoundException;
import com.mercury.endpoint.utils.EndpointDto;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("EndpointService & Helpers - Complete Unit Tests")
class EndpointServiceTest {

    @Mock
    private EndpointRepository endpointRepository;

    @InjectMocks
    private EndpointService endpointService;

    private EndpointEntity activeEndpoint;
    private EndpointEntity trashEndpoint;
    private Pageable pageable;

    @BeforeEach
    void setUp() {
        activeEndpoint = new EndpointEntity("https://api.example.com/webhook", "Webhook 1", List.of("USER_CREATED"));
        activeEndpoint.setId(1L);
        activeEndpoint.setActive(true);

        trashEndpoint = new EndpointEntity("https://api.example.com/old", "Old Webhook", List.of("USER_DELETED"));
        trashEndpoint.setId(2L);
        trashEndpoint.setActive(false);

        pageable = PageRequest.of(0, 10);
    }

    // ==========================================
    // DTO / ENTITY HELPER FUNCTIONS
    // ==========================================
    @Nested
    @DisplayName("Tests for EndpointDto and EndpointEntity helper methods")
    class HelperConversionTests {

        @Test
        @DisplayName("EndpointDto.toEntity should normalize name and subscribedEvents to lowercase and set active=true")
        void testDtoToEntity_NormalizesFieldsAndSetsActive() {
            EndpointDto dto = new EndpointDto(
                    "https://api.example.com/hook",
                    "My Custom Hook",
                    List.of("ORDER_PAID", "User_Created")
            );

            EndpointEntity entity = dto.toEntity();

            assertEquals("https://api.example.com/hook", entity.getUrl());
            assertEquals("my custom hook", entity.getName());
            assertEquals(List.of("order_paid", "user_created"), entity.getSubscribedEvents());
            assertTrue(entity.getActive());
        }

        @Test
        @DisplayName("EndpointDto.fromEntity should map entity fields and default null subscribedEvents to emptyList")
        void testDtoFromEntity_HandlesNullSubscribedEvents() {
            EndpointEntity entity = new EndpointEntity();
            entity.setUrl("https://api.example.com/hook");
            entity.setName("Hook Name");
            entity.setSubscribedEvents(null);

            EndpointDto dto = EndpointDto.fromEntity(entity);

            assertEquals("https://api.example.com/hook", dto.getUrl());
            assertEquals("hook name", dto.getName());
            assertNotNull(dto.getSubscribedEvents());
            assertTrue(dto.getSubscribedEvents().isEmpty());
        }
    }

    // ==========================================
    // CREATE
    // ==========================================
    @Nested
    @DisplayName("Tests for create method")
    class CreateTests {

        @Test
        @DisplayName("Should create a new endpoint successfully from EndpointDto with normalized fields")
        void testCreateWithDto_Success() {
            when(endpointRepository.existsByUrl("https://api.example.com/events")).thenReturn(false);
            when(endpointRepository.save(any(EndpointEntity.class))).thenAnswer(invocation -> invocation.getArgument(0));

            EndpointDto dto = new EndpointDto("https://api.example.com/events", "Event Hook", List.of("ORDER_PLACED"));
            EndpointEntity created = endpointService.create(dto);

            assertNotNull(created);
            assertEquals("https://api.example.com/events", created.getUrl());
            assertEquals("event hook", created.getName());
            assertEquals(List.of("order_placed"), created.getSubscribedEvents());
            assertTrue(created.getActive());
            assertNull(created.getId());
            verify(endpointRepository, times(1)).existsByUrl("https://api.example.com/events");
            verify(endpointRepository, times(1)).save(any(EndpointEntity.class));
        }

        @Test
        @DisplayName("Should throw ConflictException when trying to create endpoint with duplicate URL")
        void testCreate_DuplicateUrl_ThrowsConflictException() {
            when(endpointRepository.existsByUrl("https://api.example.com/webhook")).thenReturn(true);

            EndpointDto dto = new EndpointDto("https://api.example.com/webhook", "Duplicate Webhook", List.of("USER_CREATED"));

            ConflictException ex = assertThrows(ConflictException.class, () -> endpointService.create(dto));
            assertTrue(ex.getMessage().contains("https://api.example.com/webhook"));
            verify(endpointRepository, times(1)).existsByUrl("https://api.example.com/webhook");
            verify(endpointRepository, never()).save(any());
        }
    }

    // ==========================================
    // FIND ALL / FIND TRASH / PAGINATION
    // ==========================================
    @Nested
    @DisplayName("Tests for listing and pagination")
    class FindAllTests {

        @Test
        @DisplayName("Should return paginated list of active entities")
        void testFindAllActive_Success() {
            Page<EndpointEntity> page = new PageImpl<>(List.of(activeEndpoint), pageable, 1);
            when(endpointRepository.findByActiveTrue(pageable)).thenReturn(page);

            Page<EndpointEntity> result = endpointService.findAll(pageable);

            assertEquals(1, result.getTotalElements());
            assertEquals(activeEndpoint.getUrl(), result.getContent().get(0).getUrl());
            assertTrue(result.getContent().get(0).getActive());
            verify(endpointRepository, times(1)).findByActiveTrue(pageable);
        }

        @Test
        @DisplayName("Should return empty page when there are no active endpoints")
        void testFindAllActive_Empty() {
            Page<EndpointEntity> emptyPage = new PageImpl<>(List.of(), pageable, 0);
            when(endpointRepository.findByActiveTrue(pageable)).thenReturn(emptyPage);

            Page<EndpointEntity> result = endpointService.findAll(pageable);

            assertEquals(0, result.getTotalElements());
            assertTrue(result.getContent().isEmpty());
            verify(endpointRepository, times(1)).findByActiveTrue(pageable);
        }

        @Test
        @DisplayName("Should return paginated list of active endpoint DTOs")
        void testFindAllDtos_Success() {
            Page<EndpointEntity> page = new PageImpl<>(List.of(activeEndpoint), pageable, 1);
            when(endpointRepository.findByActiveTrue(pageable)).thenReturn(page);

            Page<EndpointDto> result = endpointService.findAllDtos(pageable);

            assertEquals(1, result.getTotalElements());
            assertEquals(activeEndpoint.getUrl(), result.getContent().get(0).getUrl());
            assertEquals(activeEndpoint.getName(), result.getContent().get(0).getName());
            assertEquals(activeEndpoint.getSubscribedEvents(), result.getContent().get(0).getSubscribedEvents());
            verify(endpointRepository, times(1)).findByActiveTrue(pageable);
        }

        @Test
        @DisplayName("Should return paginated list of trash endpoints (soft-deleted)")
        void testFindTrash_Success() {
            Page<EndpointEntity> trashPage = new PageImpl<>(List.of(trashEndpoint), pageable, 1);
            when(endpointRepository.findByActiveFalse(pageable)).thenReturn(trashPage);

            Page<EndpointEntity> result = endpointService.findTrash(pageable);

            assertEquals(1, result.getTotalElements());
            assertFalse(result.getContent().get(0).getActive());
            assertEquals("https://api.example.com/old", result.getContent().get(0).getUrl());
            verify(endpointRepository, times(1)).findByActiveFalse(pageable);
        }

        @Test
        @DisplayName("findAll with null active should call repository.findAll()")
        void testFindAll_WithActiveNull_CallsFindAll() {
            Page<EndpointEntity> page = new PageImpl<>(List.of(activeEndpoint, trashEndpoint), pageable, 2);
            when(endpointRepository.findAll(pageable)).thenReturn(page);

            Page<EndpointEntity> result = endpointService.findAll(pageable, null);

            assertEquals(2, result.getTotalElements());
            verify(endpointRepository, times(1)).findAll(pageable);
            verify(endpointRepository, never()).findByActive(any(), any());
        }

        @Test
        @DisplayName("findAll with active=true should call repository.findByActive(true)")
        void testFindAll_WithActiveTrue_CallsFindByActiveTrue() {
            Page<EndpointEntity> page = new PageImpl<>(List.of(activeEndpoint), pageable, 1);
            when(endpointRepository.findByActive(true, pageable)).thenReturn(page);

            Page<EndpointEntity> result = endpointService.findAll(pageable, true);

            assertEquals(1, result.getTotalElements());
            verify(endpointRepository, times(1)).findByActive(true, pageable);
        }

        @Test
        @DisplayName("findAll with active=false should call repository.findByActive(false)")
        void testFindAll_WithActiveFalse_CallsFindByActiveFalse() {
            Page<EndpointEntity> page = new PageImpl<>(List.of(trashEndpoint), pageable, 1);
            when(endpointRepository.findByActive(false, pageable)).thenReturn(page);

            Page<EndpointEntity> result = endpointService.findAll(pageable, false);

            assertEquals(1, result.getTotalElements());
            verify(endpointRepository, times(1)).findByActive(false, pageable);
        }
    }

    // ==========================================
    // FIND URLS BY SUBSCRIBED EVENT
    // ==========================================
    @Nested
    @DisplayName("Tests for finding URLs by subscribedEvents")
    class FindUrlsBySubscribedEventTests {

        @Test
        @DisplayName("Should normalize event to lowercase and return list of subscribed URLs")
        void testFindUrlsBySubscribedEvent_Success() {
            List<String> expectedUrls = List.of("https://api.example.com/webhook1", "https://api.example.com/webhook2");
            when(endpointRepository.findUrlsBySubscribedEvent("user_created")).thenReturn(expectedUrls);

            List<String> urls = endpointService.findUrlsBySubscribedEvent("USER_CREATED");

            assertNotNull(urls);
            assertEquals(2, urls.size());
            assertEquals(expectedUrls, urls);
            verify(endpointRepository, times(1)).findUrlsBySubscribedEvent("user_created");
        }

        @Test
        @DisplayName("Should return empty list when no endpoints are subscribed to the event")
        void testFindUrlsBySubscribedEvent_NoMatches() {
            when(endpointRepository.findUrlsBySubscribedEvent("non_existing_event")).thenReturn(List.of());

            List<String> urls = endpointService.findUrlsBySubscribedEvent("NON_EXISTING_EVENT");

            assertNotNull(urls);
            assertTrue(urls.isEmpty());
            verify(endpointRepository, times(1)).findUrlsBySubscribedEvent("non_existing_event");
        }

        @Test
        @DisplayName("Should return empty list without querying repository when event is null or blank")
        void testFindUrlsBySubscribedEvent_NullOrBlank() {
            List<String> urlsNull = endpointService.findUrlsBySubscribedEvent(null);
            List<String> urlsEmpty = endpointService.findUrlsBySubscribedEvent("");
            List<String> urlsSpaces = endpointService.findUrlsBySubscribedEvent("   ");

            assertTrue(urlsNull.isEmpty());
            assertTrue(urlsEmpty.isEmpty());
            assertTrue(urlsSpaces.isEmpty());
            verify(endpointRepository, never()).findUrlsBySubscribedEvent(any());
        }

        @Test
        @DisplayName("Should trim extra whitespace and lowercase event name before searching")
        void testFindUrlsBySubscribedEvent_TrimsAndLowercasesEventName() {
            when(endpointRepository.findUrlsBySubscribedEvent("order_placed")).thenReturn(List.of("https://api.example.com/orders"));

            List<String> urls = endpointService.findUrlsBySubscribedEvent("  ORDER_PLACED  ");

            assertEquals(1, urls.size());
            assertEquals("https://api.example.com/orders", urls.get(0));
            verify(endpointRepository, times(1)).findUrlsBySubscribedEvent("order_placed");
        }
    }

    // ==========================================
    // FIND BY ID
    // ==========================================
    @Nested
    @DisplayName("Tests for findById method")
    class FindByIdTests {

        @Test
        @DisplayName("Should find endpoint by ID successfully")
        void testFindById_Success() {
            when(endpointRepository.findById(1L)).thenReturn(Optional.of(activeEndpoint));

            EndpointEntity result = endpointService.findById(1L);

            assertNotNull(result);
            assertEquals(1L, result.getId());
            assertEquals("https://api.example.com/webhook", result.getUrl());
            verify(endpointRepository, times(1)).findById(1L);
        }

        @Test
        @DisplayName("Should throw ResourceNotFoundException when ID does not exist")
        void testFindById_NotFound_ThrowsResourceNotFoundException() {
            when(endpointRepository.findById(99L)).thenReturn(Optional.empty());

            ResourceNotFoundException ex = assertThrows(ResourceNotFoundException.class, () -> endpointService.findById(99L));
            assertTrue(ex.getMessage().contains("99"));
            verify(endpointRepository, times(1)).findById(99L);
        }

        @Test
        @DisplayName("findDtoById should return DTO when ID exists")
        void testFindDtoById_Success() {
            when(endpointRepository.findById(1L)).thenReturn(Optional.of(activeEndpoint));

            EndpointDto dto = endpointService.findDtoById(1L);

            assertNotNull(dto);
            assertEquals(activeEndpoint.getUrl(), dto.getUrl());
            assertEquals(activeEndpoint.getName(), dto.getName());
            assertEquals(activeEndpoint.getSubscribedEvents(), dto.getSubscribedEvents());
        }

        @Test
        @DisplayName("findDtoById should throw ResourceNotFoundException when ID does not exist")
        void testFindDtoById_NotFound_ThrowsException() {
            when(endpointRepository.findById(99L)).thenReturn(Optional.empty());

            assertThrows(ResourceNotFoundException.class, () -> endpointService.findDtoById(99L));
        }
    }

    // ==========================================
    // UPDATE
    // ==========================================
    @Nested
    @DisplayName("Tests for update method")
    class UpdateTests {

        @Test
        @DisplayName("Should update endpoint successfully from EndpointDto with normalized fields")
        void testUpdateWithDto_Success() {
            when(endpointRepository.findById(1L)).thenReturn(Optional.of(activeEndpoint));
            when(endpointRepository.existsByUrlAndIdNot("https://api.example.com/updated", 1L)).thenReturn(false);
            when(endpointRepository.save(any(EndpointEntity.class))).thenAnswer(invocation -> invocation.getArgument(0));

            EndpointDto updateDto = new EndpointDto("https://api.example.com/updated", "Updated Name", List.of("EVENT_V2"));
            EndpointEntity updated = endpointService.update(1L, updateDto);

            assertNotNull(updated);
            assertEquals("https://api.example.com/updated", updated.getUrl());
            assertEquals("updated name", updated.getName());
            assertEquals(List.of("event_v2"), updated.getSubscribedEvents());
            verify(endpointRepository, times(1)).save(activeEndpoint);
        }

        @Test
        @DisplayName("Should throw ResourceNotFoundException when updating non-existent endpoint with DTO")
        void testUpdateWithDto_NotFound_ThrowsException() {
            when(endpointRepository.findById(99L)).thenReturn(Optional.empty());

            EndpointDto updateDto = new EndpointDto("https://api.example.com/updated", "Name", List.of());

            assertThrows(ResourceNotFoundException.class, () -> endpointService.update(99L, updateDto));
            verify(endpointRepository, never()).save(any());
        }

        @Test
        @DisplayName("Should throw ConflictException when trying to update to a URL already used by another endpoint")
        void testUpdateWithDto_DuplicateUrl_ThrowsConflictException() {
            when(endpointRepository.findById(1L)).thenReturn(Optional.of(activeEndpoint));
            when(endpointRepository.existsByUrlAndIdNot("https://api.example.com/existing", 1L)).thenReturn(true);

            EndpointDto updateDto = new EndpointDto("https://api.example.com/existing", "Conflicting Name", List.of("EVENT_V2"));

            ConflictException ex = assertThrows(ConflictException.class, () -> endpointService.update(1L, updateDto));
            assertTrue(ex.getMessage().contains("https://api.example.com/existing"));
            verify(endpointRepository, never()).save(any());
        }

        @Test
        @DisplayName("Should update endpoint successfully from EndpointEntity")
        void testUpdateWithEntity_Success() {
            when(endpointRepository.findById(1L)).thenReturn(Optional.of(activeEndpoint));
            when(endpointRepository.existsByUrlAndIdNot("https://api.example.com/new-url", 1L)).thenReturn(false);
            when(endpointRepository.save(any(EndpointEntity.class))).thenAnswer(invocation -> invocation.getArgument(0));

            EndpointEntity entityUpdate = new EndpointEntity("https://api.example.com/new-url", "New Name", List.of("EVENT_3"));
            entityUpdate.setActive(false);

            EndpointEntity result = endpointService.update(1L, entityUpdate);

            assertNotNull(result);
            assertEquals("https://api.example.com/new-url", result.getUrl());
            assertEquals("new name", result.getName());
            assertEquals(List.of("event_3"), result.getSubscribedEvents());
            assertFalse(result.getActive());
            verify(endpointRepository, times(1)).save(activeEndpoint);
        }

        @Test
        @DisplayName("Should skip duplicate URL check when updatedData.getUrl() is null")
        void testUpdateWithEntity_WhenUrlNull_SkipsDuplicateUrlCheck() {
            when(endpointRepository.findById(1L)).thenReturn(Optional.of(activeEndpoint));
            when(endpointRepository.save(any(EndpointEntity.class))).thenAnswer(invocation -> invocation.getArgument(0));

            EndpointEntity entityUpdate = new EndpointEntity(null, "Null Url Name", List.of("EVENT_3"));

            EndpointEntity result = endpointService.update(1L, entityUpdate);

            assertNull(result.getUrl());
            assertEquals("null url name", result.getName());
            verify(endpointRepository, never()).existsByUrlAndIdNot(any(), any());
            verify(endpointRepository, times(1)).save(activeEndpoint);
        }

        @Test
        @DisplayName("Should preserve active status when updatedData.getActive() is null")
        void testUpdateWithEntity_WhenActiveNull_PreservesExistingActive() {
            when(endpointRepository.findById(1L)).thenReturn(Optional.of(activeEndpoint));
            when(endpointRepository.existsByUrlAndIdNot("https://api.example.com/new-url", 1L)).thenReturn(false);
            when(endpointRepository.save(any(EndpointEntity.class))).thenAnswer(invocation -> invocation.getArgument(0));

            EndpointEntity entityUpdate = new EndpointEntity("https://api.example.com/new-url", "New Name", List.of("EVENT_3"));
            entityUpdate.setActive(null);

            EndpointEntity result = endpointService.update(1L, entityUpdate);

            assertNotNull(result);
            assertTrue(result.getActive());
            verify(endpointRepository, times(1)).save(activeEndpoint);
        }

        @Test
        @DisplayName("Should throw ResourceNotFoundException when updating non-existent endpoint with Entity")
        void testUpdateWithEntity_NotFound_ThrowsException() {
            when(endpointRepository.findById(99L)).thenReturn(Optional.empty());

            EndpointEntity entityUpdate = new EndpointEntity("https://api.example.com/new-url", "New", List.of());

            assertThrows(ResourceNotFoundException.class, () -> endpointService.update(99L, entityUpdate));
            verify(endpointRepository, never()).save(any());
        }

        @Test
        @DisplayName("Should throw ConflictException when updating with Entity if URL belongs to another endpoint")
        void testUpdateWithEntity_DuplicateUrl_ThrowsConflictException() {
            when(endpointRepository.findById(1L)).thenReturn(Optional.of(activeEndpoint));
            when(endpointRepository.existsByUrlAndIdNot("https://api.example.com/conflict", 1L)).thenReturn(true);

            EndpointEntity entityUpdate = new EndpointEntity("https://api.example.com/conflict", "Conflict", List.of());

            assertThrows(ConflictException.class, () -> endpointService.update(1L, entityUpdate));
            verify(endpointRepository, never()).save(any());
        }
    }

    // ==========================================
    // DELETE / HARD DELETE / RESTORE
    // ==========================================
    @Nested
    @DisplayName("Tests for deletion and restoration")
    class DeleteAndRestoreTests {

        @Test
        @DisplayName("Safe delete: Should move to trash if endpoint is active (returns true)")
        void testSafeDeleteWhenActive() {
            when(endpointRepository.findById(1L)).thenReturn(Optional.of(activeEndpoint));
            when(endpointRepository.save(any(EndpointEntity.class))).thenAnswer(invocation -> invocation.getArgument(0));

            boolean movedToTrash = endpointService.delete(1L);

            assertTrue(movedToTrash);
            assertFalse(activeEndpoint.getActive());
            verify(endpointRepository, times(1)).save(activeEndpoint);
            verify(endpointRepository, never()).delete(any());
        }

        @Test
        @DisplayName("Hard delete: Should permanently delete from database if endpoint is already in trash (returns false)")
        void testHardDeleteWhenInTrash() {
            when(endpointRepository.findById(2L)).thenReturn(Optional.of(trashEndpoint));

            boolean movedToTrash = endpointService.delete(2L);

            assertFalse(movedToTrash);
            verify(endpointRepository, times(1)).delete(trashEndpoint);
            verify(endpointRepository, never()).save(trashEndpoint);
        }

        @Test
        @DisplayName("Should throw ResourceNotFoundException when trying to delete non-existent endpoint")
        void testDelete_NotFound_ThrowsException() {
            when(endpointRepository.findById(99L)).thenReturn(Optional.empty());

            assertThrows(ResourceNotFoundException.class, () -> endpointService.delete(99L));
            verify(endpointRepository, never()).save(any());
            verify(endpointRepository, never()).delete(any());
        }

        @Test
        @DisplayName("Should restore endpoint from trash successfully")
        void testRestoreFromTrash_Success() {
            when(endpointRepository.findById(2L)).thenReturn(Optional.of(trashEndpoint));
            when(endpointRepository.save(any(EndpointEntity.class))).thenAnswer(invocation -> invocation.getArgument(0));

            EndpointEntity restored = endpointService.restoreFromTrash(2L);

            assertNotNull(restored);
            assertTrue(restored.getActive());
            verify(endpointRepository, times(1)).save(trashEndpoint);
        }

        @Test
        @DisplayName("Should throw ResourceNotFoundException when trying to restore non-existent endpoint")
        void testRestoreFromTrash_NotFound_ThrowsException() {
            when(endpointRepository.findById(99L)).thenReturn(Optional.empty());

            assertThrows(ResourceNotFoundException.class, () -> endpointService.restoreFromTrash(99L));
            verify(endpointRepository, never()).save(any());
        }

        @Test
        @DisplayName("hardDelete should remove endpoint directly regardless of status")
        void testHardDelete_Success() {
            when(endpointRepository.findById(1L)).thenReturn(Optional.of(activeEndpoint));

            endpointService.hardDelete(1L);

            verify(endpointRepository, times(1)).delete(activeEndpoint);
        }

        @Test
        @DisplayName("hardDelete should throw ResourceNotFoundException when endpoint does not exist")
        void testHardDelete_NotFound_ThrowsException() {
            when(endpointRepository.findById(99L)).thenReturn(Optional.empty());

            assertThrows(ResourceNotFoundException.class, () -> endpointService.hardDelete(99L));
            verify(endpointRepository, never()).delete(any());
        }
    }
}
