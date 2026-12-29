import type { ReviewFilters, ReviewList } from '@/types/review'

import { http } from './http'

export const REVIEWS_URL = '/api/v1/reviews'

/** A04 */
export async function fetchReviews({ clientRef, status }: ReviewFilters): Promise<ReviewList> {
  const { data } = await http.get<ReviewList>(REVIEWS_URL, {
    params: { clientRef: clientRef || undefined, status: status || undefined },
  })
  if (!Array.isArray(data.items) || !data.counts)
    throw new Error('The response is not a review list')
  return data
}
