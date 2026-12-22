/*
 * #%L
 * ImgLib2: a general-purpose, multidimensional image processing library.
 * %%
 * Copyright (C) 2009 - 2026 Tobias Pietzsch, Stephan Preibisch, Stephan Saalfeld,
 * John Bogovic, Albert Cardona, Barry DeZonia, Christian Dietz, Jan Funke,
 * Aivar Grislis, Jonathan Hale, Grant Harris, Stefan Helfrich, Mark Hiner,
 * Martin Horn, Steffen Jaensch, Lee Kamentsky, Larry Lindsey, Melissa Linkert,
 * Mark Longair, Brian Northan, Nick Perry, Curtis Rueden, Johannes Schindelin,
 * Jean-Yves Tinevez and Michael Zinsmaier.
 * %%
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions are met:
 *
 * 1. Redistributions of source code must retain the above copyright notice,
 *    this list of conditions and the following disclaimer.
 * 2. Redistributions in binary form must reproduce the above copyright notice,
 *    this list of conditions and the following disclaimer in the documentation
 *    and/or other materials provided with the distribution.
 *
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS"
 * AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE
 * IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE
 * ARE DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT HOLDERS OR CONTRIBUTORS BE
 * LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR
 * CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF
 * SUBSTITUTE GOODS OR SERVICES; LOSS OF USE, DATA, OR PROFITS; OR BUSINESS
 * INTERRUPTION) HOWEVER CAUSED AND ON ANY THEORY OF LIABILITY, WHETHER IN
 * CONTRACT, STRICT LIABILITY, OR TORT (INCLUDING NEGLIGENCE OR OTHERWISE)
 * ARISING IN ANY WAY OUT OF THE USE OF THIS SOFTWARE, EVEN IF ADVISED OF THE
 * POSSIBILITY OF SUCH DAMAGE.
 * #L%
 */

package net.imglib2.img.planar;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;

import java.util.Arrays;

import org.junit.Test;

import net.imglib2.Cursor;
import net.imglib2.Point;
import net.imglib2.RandomAccess;
import net.imglib2.type.numeric.integer.IntType;

/**
 * Tests the multi-dimensional moves of {@link PlanarRandomAccess}:
 * {@code move( int[] )}, {@code move( long[] )} and
 * {@code move( Localizable )}. Every voxel holds its own linear index, so
 * reading the wrong plane gives a wrong value. For every distance with
 * components in {-1, 0, 1} (and some larger ones), the position and the value
 * after the move must be those of the target position.
 */
public class PlanarRandomAccessTest
{
	private static final int MOVE_INT = 0, MOVE_LONG = 1, MOVE_LOCALIZABLE = 2;

	private static final String[] MOVE_NAME = { "move( int[] )", "move( long[] )", "move( Localizable )" };

	@Test
	public void testMove3D()
	{
		testAllUnitMoves( new long[] { 3, 4, 5 } );
	}

	@Test
	public void testMove4D()
	{
		testAllUnitMoves( new long[] { 3, 4, 5, 3 } );
	}

	@Test
	public void testMove5D()
	{
		testAllUnitMoves( new long[] { 3, 3, 4, 3, 5 } );
	}

	@Test
	public void testMoveDifferentDistancesPerDimension()
	{
		final long[] dims = { 4, 3, 6, 5, 4 };
		final PlanarImg< IntType, ? > img = indexImg( dims );
		final long[] start = { 1, 1, 2, 2, 1 };
		final long[][] distances = {
				{ 0, 0, 1, 2, 0 },
				{ 0, 0, 2, -1, 0 },
				{ 0, 0, 0, 2, 1 },
				{ 0, 0, 3, -2, 2 },
				{ 2, 1, -2, 1, -1 },
				{ -1, 0, 0, 0, 2 } };
		for ( final long[] distance : distances )
			for ( int variant = 0; variant < 3; variant++ )
				checkMove( img, dims, start, distance, variant );
	}

	@Test
	public void testSuccessiveMoves()
	{
		final long[] dims = { 3, 3, 4, 3, 5 };
		final PlanarImg< IntType, ? > img = indexImg( dims );
		final long[][] distances = {
				{ 1, 0, 1, 0, 0 },
				{ 0, 1, 0, 1, 0 },
				{ 0, 0, 1, 0, 2 },
				{ -1, 0, 0, 1, -1 },
				{ 0, -1, -2, -2, 1 } };
		for ( int variant = 0; variant < 3; variant++ )
		{
			final RandomAccess< IntType > ra = img.randomAccess();
			final long[] expected = new long[ dims.length ];
			ra.setPosition( expected );
			for ( final long[] distance : distances )
			{
				move( ra, distance, variant );
				for ( int d = 0; d < dims.length; d++ )
					expected[ d ] += distance[ d ];
				final String msg = MOVE_NAME[ variant ] + " by " + Arrays.toString( distance );
				assertArrayEquals( msg + ": position", expected, ra.positionAsLongArray() );
				assertEquals( msg + ": value", index( expected, dims ), ra.get().get() );
			}
		}
	}

	/** from the centre of an image of at least 3 in every dimension, every distance with components in {-1, 0, 1} **/
	private static void testAllUnitMoves( final long[] dims )
	{
		final int n = dims.length;
		final PlanarImg< IntType, ? > img = indexImg( dims );
		final long[] start = new long[ n ];
		Arrays.fill( start, 1 );
		final long[] distance = new long[ n ];
		final int nCombinations = ( int ) Math.pow( 3, n );
		for ( int k = 0; k < nCombinations; k++ )
		{
			int r = k;
			for ( int d = 0; d < n; d++ )
			{
				distance[ d ] = r % 3 - 1;
				r /= 3;
			}
			for ( int variant = 0; variant < 3; variant++ )
				checkMove( img, dims, start, distance, variant );
		}
	}

	private static void checkMove( final PlanarImg< IntType, ? > img, final long[] dims, final long[] start, final long[] distance, final int variant )
	{
		final int n = dims.length;
		final long[] target = new long[ n ];
		for ( int d = 0; d < n; d++ )
			target[ d ] = start[ d ] + distance[ d ];

		final RandomAccess< IntType > ra = img.randomAccess();
		ra.setPosition( start );
		move( ra, distance, variant );

		final String msg = MOVE_NAME[ variant ] + " by " + Arrays.toString( distance ) + " from " + Arrays.toString( start );
		assertArrayEquals( msg + ": position", target, ra.positionAsLongArray() );
		assertEquals( msg + ": value", index( target, dims ), ra.get().get() );
	}

	private static void move( final RandomAccess< ? > ra, final long[] distance, final int variant )
	{
		switch ( variant )
		{
		case MOVE_INT:
			final int[] intDistance = new int[ distance.length ];
			for ( int d = 0; d < distance.length; d++ )
				intDistance[ d ] = ( int ) distance[ d ];
			ra.move( intDistance );
			break;
		case MOVE_LONG:
			ra.move( distance.clone() );
			break;
		case MOVE_LOCALIZABLE:
			ra.move( new Point( distance.clone() ) );
			break;
		}
	}

	/** a planar image of dims whose every voxel holds its linear index (x fastest) **/
	private static PlanarImg< IntType, ? > indexImg( final long[] dims )
	{
		final PlanarImg< IntType, ? > img = PlanarImgs.ints( dims );
		final Cursor< IntType > c = img.localizingCursor();
		final long[] pos = new long[ dims.length ];
		while ( c.hasNext() )
		{
			c.fwd();
			c.localize( pos );
			c.get().set( index( pos, dims ) );
		}
		return img;
	}

	private static int index( final long[] pos, final long[] dims )
	{
		long index = 0;
		for ( int d = dims.length - 1; d >= 0; d-- )
			index = index * dims[ d ] + pos[ d ];
		return ( int ) index;
	}
}
