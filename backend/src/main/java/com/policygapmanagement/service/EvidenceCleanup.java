package com.policygapmanagement.service;

import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.policygapmanagement.entity.Evidence;
import com.policygapmanagement.repository.EvidenceRepository;

/**
 * Removes report files whose response was not saved. Only looks at files that this application instance stored
 * itself. It never searches the storage, so it cannot remove the files of another database by mistake.
 */
@Component
public class EvidenceCleanup {

	private static final Logger log = LoggerFactory.getLogger(EvidenceCleanup.class);

	private final Set<String> abandoned = ConcurrentHashMap.newKeySet();

	private final EvidenceRepository evidence;

	private final EvidenceStorage storage;

	public EvidenceCleanup(EvidenceRepository evidence, EvidenceStorage storage) {
		this.evidence = evidence;
		this.storage = storage;
	}

	/** Call this only after the transaction has ended. The files are removed by the next {@link #run}. */
	void discard(Collection<String> keys) {
		abandoned.addAll(keys);
	}

	/** Tries again every minute until everything is removed. */
	@Scheduled(initialDelay = 1, fixedDelay = 1, timeUnit = TimeUnit.MINUTES)
	public void run() {
		List<String> keys = List.copyOf(abandoned);
		if (keys.isEmpty()) {
			return;
		}
		try {
			// If the connection broke during the commit, the response may have been saved after all.
			Set<String> used = evidence.findByBlobKeyIn(keys)
				.stream()
				.map(Evidence::getBlobKey)
				.collect(Collectors.toSet());
			for (String key : keys) {
				if (!used.contains(key)) {
					storage.delete(key);
				}
				abandoned.remove(key);
			}
		}
		catch (RuntimeException ex) {
			log.warn("Unused evidence files are waiting to be removed: {}", abandoned.size(), ex);
		}
	}

}
