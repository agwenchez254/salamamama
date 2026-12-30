import { Observable, catchError, concat, debounceTime, distinctUntilChanged, map, of, switchMap } from 'rxjs';

export type SearchState<T> =
  | { status: 'idle'; term: string }
  | { status: 'short'; term: string }
  | { status: 'loading'; term: string }
  | { status: 'done'; term: string; items: T[] }
  | { status: 'error'; term: string; error: unknown };

/**
 * Live search for a SINGLE input: waits `wait` ms after the last keystroke, skips repeats, and drops stale responses
 * (switchMap), so no Search button is needed. An empty box goes back to `idle`; fewer than `minLength` characters is `short`.
 * Forms where several inputs together define the query keep an explicit Search button instead.
 */
export function debouncedSearch<T>(typed$: Observable<string>, run: (term: string) => Observable<T[]>, minLength = 2, wait = 300): Observable<SearchState<T>> {
  return typed$.pipe(
    map((v) => v.trim()),
    debounceTime(wait),
    distinctUntilChanged(),
    switchMap((term): Observable<SearchState<T>> => {
      if (term.length === 0) return of({ status: 'idle', term });
      if (term.length < minLength) return of({ status: 'short', term });
      return concat(
        of<SearchState<T>>({ status: 'loading', term }),
        run(term).pipe(
          map((items): SearchState<T> => ({ status: 'done', term, items })),
          catchError((error) => of<SearchState<T>>({ status: 'error', term, error })),
        ),
      );
    }),
  );
}
