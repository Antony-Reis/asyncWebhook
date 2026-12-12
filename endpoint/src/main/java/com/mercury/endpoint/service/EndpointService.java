package com.mercury.endpoint.service;

import com.mercury.endpoint.database.model.EndpointEntity;
import com.mercury.endpoint.database.repository.EndpointRepository;
import com.mercury.endpoint.exception.ConflictException;
import com.mercury.endpoint.exception.ResourceNotFoundException;
import com.mercury.endpoint.utils.EndpointDto;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class EndpointService {

    private final EndpointRepository endpointRepository;

    public EndpointService(EndpointRepository endpointRepository) {
        this.endpointRepository = endpointRepository;
    }

    /**
     * Creates a new Endpoint from EndpointDto (without id and without active).
     * Throws ConflictException if an endpoint with the same URL already exists.
     */
    @Transactional
    public EndpointEntity create(EndpointDto dto) {
        if (endpointRepository.existsByUrl(dto.getUrl())) {
            throw new ConflictException("An endpoint with this URL already exists: " + dto.getUrl());
        }
        EndpointEntity entity = dto.toEntity();
        return endpointRepository.save(entity);
    }

    /**
     * Returns a paginated list of active endpoints (outside the trash).
     */
    @Transactional(readOnly = true)
    public Page<EndpointEntity> findAll(Pageable pageable) {
        return endpointRepository.findByActiveTrue(pageable);
    }

    /**
     * Returns a paginated list of DTOs of active endpoints.
     */
    @Transactional(readOnly = true)
    public Page<EndpointDto> findAllDtos(Pageable pageable) {
        return endpointRepository.findByActiveTrue(pageable)
                .map(EndpointDto::fromEntity);
    }

    /**
     * Returns a paginated list of trash endpoints (deactivated/soft-deleted).
     */
    @Transactional(readOnly = true)
    public Page<EndpointEntity> findTrash(Pageable pageable) {
        return endpointRepository.findByActiveFalse(pageable);
    }

    /**
     * Returns only a list of all URLs of active endpoints subscribed to a specific event.
     *
     * @param event Name of the searched event (e.g., "USER_CREATED")
     * @return List containing only the URLs of subscribed endpoints
     */
    @Transactional(readOnly = true)
    public List<String> findUrlsBySubscribedEvent(String event) {
        if (event == null || event.trim().isEmpty()) {
            return List.of();
        }
        return endpointRepository.findUrlsBySubscribedEvent(event.trim().toLowerCase(java.util.Locale.ROOT));
    }

    /**
     * Returns a paginated list with optional filter by status (active or trash).
     * If active is null, returns all records.
     */
    @Transactional(readOnly = true)
    public Page<EndpointEntity> findAll(Pageable pageable, Boolean active) {
        if (active == null) {
            return endpointRepository.findAll(pageable);
        }
        return endpointRepository.findByActive(active, pageable);
    }

    /**
     * Finds an Endpoint by ID.
     */
    @Transactional(readOnly = true)
    public EndpointEntity findById(Long id) {
        return endpointRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Endpoint not found with ID: " + id));
    }

    /**
     * Finds an Endpoint by ID and returns it as a DTO.
     */
    @Transactional(readOnly = true)
    public EndpointDto findDtoById(Long id) {
        return EndpointDto.fromEntity(findById(id));
    }

    /**
     * Updates existing Endpoint data from EndpointDto.
     * Throws ConflictException if another endpoint already uses the same URL.
     */
    @Transactional
    public EndpointEntity update(Long id, EndpointDto dto) {
        EndpointEntity existing = findById(id);
        if (endpointRepository.existsByUrlAndIdNot(dto.getUrl(), id)) {
            throw new ConflictException("Another endpoint with this URL already exists: " + dto.getUrl());
        }
        existing.setUrl(dto.getUrl());
        existing.setName(dto.getName());
        existing.setSubscribedEvents(dto.getSubscribedEvents());
        return endpointRepository.save(existing);
    }

    /**
     * Updates existing Endpoint data from an entity.
     * Throws ConflictException if another endpoint already uses the same URL.
     */
    @Transactional
    public EndpointEntity update(Long id, EndpointEntity updatedData) {
        EndpointEntity existing = findById(id);
        if (updatedData.getUrl() != null && endpointRepository.existsByUrlAndIdNot(updatedData.getUrl(), id)) {
            throw new ConflictException("Another endpoint with this URL already exists: " + updatedData.getUrl());
        }
        existing.setUrl(updatedData.getUrl());
        existing.setName(updatedData.getName());
        existing.setSubscribedEvents(updatedData.getSubscribedEvents());

        if (updatedData.getActive() != null) {
            existing.setActive(updatedData.getActive());
        }

        return endpointRepository.save(existing);
    }

    /**
     * Deletion logic:
     * - If the endpoint is active: moves to trash (safe/soft delete).
     * - If the endpoint is already in trash: performs permanent deletion (hard delete).
     *
     * @param id ID of the endpoint to be deleted
     * @return true if moved to trash (soft delete), false if permanently deleted (hard delete)
     */
    @Transactional
    public boolean delete(Long id) {
        EndpointEntity endpoint = findById(id);

        if (Boolean.TRUE.equals(endpoint.getActive())) {
            // Safe Delete -> Move to trash
            endpoint.setActive(false);
            endpointRepository.save(endpoint);
            return true;
        } else {
            // Hard Delete -> Permanently remove from database
            endpointRepository.delete(endpoint);
            return false;
        }
    }

    /**
     * Restores an Endpoint from the trash back to active status.
     */
    @Transactional
    public EndpointEntity restoreFromTrash(Long id) {
        EndpointEntity endpoint = findById(id);
        endpoint.setActive(true);
        return endpointRepository.save(endpoint);
    }

    /**
     * Directly executes permanent deletion (hard delete), regardless of status.
     */
    @Transactional
    public void hardDelete(Long id) {
        EndpointEntity endpoint = findById(id);
        endpointRepository.delete(endpoint);
    }
}
