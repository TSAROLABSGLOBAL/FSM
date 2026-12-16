import { NextRequest, NextResponse } from 'next/server';
import { resolveBackendBaseUrl } from '@/lib/server-backend-fetch';

// Vision photo bytes need their own route: the generic /api/backend proxy reads upstream
// responses with response.text(), which corrupts binary payloads.
export async function GET(
  request: NextRequest,
  { params }: { params: Promise<{ photoId: string }> }
) {
  const { photoId } = await params;
  const auth = request.headers.get('authorization');
  if (!auth) {
    return NextResponse.json({ error: 'Missing Authorization header' }, { status: 401 });
  }

  const baseUrl = resolveBackendBaseUrl(
    process.env.PROCESS_SERVICE_INTERNAL_URL,
    process.env.NEXT_PUBLIC_PROCESS_SERVICE_URL,
    'http://localhost:8080'
  );
  const target = `${baseUrl}/api/v1/vision/photos/${encodeURIComponent(photoId)}/content`;

  let upstream: Response;
  try {
    upstream = await fetch(target, {
      headers: { Authorization: auth },
      cache: 'no-store',
    });
  } catch (err) {
    return NextResponse.json(
      {
        error: 'Could not reach the vision service',
        details: err instanceof Error ? err.message : String(err),
      },
      { status: 502 }
    );
  }

  if (!upstream.ok) {
    return NextResponse.json(
      { error: `Vision photo request failed (${upstream.status})` },
      { status: upstream.status }
    );
  }

  const body = await upstream.arrayBuffer();
  return new NextResponse(body, {
    status: 200,
    headers: {
      'Content-Type': upstream.headers.get('content-type') || 'image/jpeg',
      'Cache-Control': 'private, max-age=300',
    },
  });
}
