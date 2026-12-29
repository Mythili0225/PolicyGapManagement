import type { ReviewFilters, ReviewList } from '@/types/review'
import type { ReviewDetail } from '@/types/reviewDetail'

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

/** A05 */
export async function fetchReview(reviewId: string): Promise<ReviewDetail> {
  const { data } = await http.get<ReviewDetail>(`${REVIEWS_URL}/${reviewId}`)
  if (!data.assignment || !data.policy) throw new Error('The response is not a review')
  return data
}
